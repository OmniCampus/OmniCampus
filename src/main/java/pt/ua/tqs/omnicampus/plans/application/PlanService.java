package pt.ua.tqs.omnicampus.plans.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.dto.BikeResponse;
import pt.ua.tqs.omnicampus.payments.application.ChargeOutcome;
import pt.ua.tqs.omnicampus.payments.application.FineService;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts.ChargeStep;
import pt.ua.tqs.omnicampus.payments.application.PaymentService;
import pt.ua.tqs.omnicampus.payments.domain.PaymentGatewayUnavailableException;
import pt.ua.tqs.omnicampus.plans.api.PlanResponse;
import pt.ua.tqs.omnicampus.plans.api.SubscribeRequest;
import pt.ua.tqs.omnicampus.plans.api.SubscriptionResponse;
import pt.ua.tqs.omnicampus.plans.api.WaitingRequestResponse;
import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;
import pt.ua.tqs.omnicampus.plans.domain.WaitingListRequest;
import pt.ua.tqs.omnicampus.plans.domain.WaitingStatus;
import pt.ua.tqs.omnicampus.plans.infrastructure.RentalPlanRepository;
import pt.ua.tqs.omnicampus.plans.infrastructure.WaitingListRepository;
import pt.ua.tqs.omnicampus.service.BikeService;
import pt.ua.tqs.omnicampus.service.UserService;

/** Rental plans (plans module): BR-11 through the calendar, BR-12 here, BR-13 through the fleet, BR-14 with payment. */
@Service
public class PlanService {

    public static final String ACTIVE_PLAN = "user already has an active plan or waiting request";
    public static final String REFUND_DECLINED = "deposit refund declined";
    /** The states that hold a bike and the user's place, so a second plan is refused (BR-12). */
    static final Set<PlanStatus> HOLDING = EnumSet.of(PlanStatus.PENDING_PAYMENT, PlanStatus.ACTIVE);
    /** The requests that still hold the user's place in the list (BR-12). */
    static final Set<WaitingStatus> OPEN_REQUESTS = EnumSet.of(WaitingStatus.WAITING);
    private static final Logger LOG = LoggerFactory.getLogger(PlanService.class);

    private final RentalPlanRepository planRepository;
    private final WaitingListRepository waitingList;
    private final BikeService bikes;
    private final UserService users;
    private final FineService fines;
    private final PlanRules rules;
    private final PlanCheckout checkout;
    private final PaymentService payments;
    private final Clock clock;

    public PlanService(RentalPlanRepository planRepository, WaitingListRepository waitingList, BikeService bikes,
                       UserService users, FineService fines, PlanRules rules, PlanCheckout checkout,
                       PaymentService payments, Clock clock) {
        this.planRepository = planRepository;
        this.waitingList = waitingList;
        this.bikes = bikes;
        this.users = users;
        this.fines = fines;
        this.rules = rules;
        this.checkout = checkout;
        this.payments = payments;
        this.clock = clock;
    }

    /**
     * Subscribes the caller to a plan from today, with a free plan bike of the type held for them (BR-13); when none
     * is free, the request joins the waiting list instead. The plan waits for its payment before it is ACTIVE (BR-14).
     * A user with an unpaid fine is refused (BR-23). The user's row is locked, so concurrent requests of one user
     * cannot give them two plans or requests (BR-12).
     */
    @Transactional
    public SubscriptionResponse subscribe(String email, SubscribeRequest request) {
        String userId = users.lockedIdOf(email);
        if (planRepository.existsByUserIdAndStatusIn(userId, HOLDING)
            || waitingList.existsByUserIdAndStatusIn(userId, OPEN_REQUESTS)) {
            throw new BusinessRuleViolationException(ACTIVE_PLAN);
        }
        if (fines.hasUnpaidFines(userId)) {
            throw new BusinessRuleViolationException(FineService.UNPAID_FINES);
        }
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, rules.timeZone());
        // Checked before a bike is held: a date outside the calendar is refused for everyone.
        rules.calendar().endOf(request.planType(), today);
        Optional<BikeResponse> bike = bikes.holdFreePlanBike(request.bikeType());
        if (bike.isEmpty()) {
            WaitingListRequest waiting = waitingList.save(WaitingListRequest.join(UUID.randomUUID().toString(), userId,
                request.planType(), request.bikeType(), now));
            LOG.info("no free {} plan bike: user {} joins the waiting list", request.bikeType(), userId);
            return SubscriptionResponse.waiting(WaitingRequestResponse.of(waiting, positionOf(waiting)));
        }
        // Refused inside this transaction, so the bike is released again when the user has no card to pay with.
        checkout.requireCard(userId);
        RentalPlan plan = planRepository.save(RentalPlan.subscribe(UUID.randomUUID().toString(), userId,
            bike.get().id(), request.planType(), today, rules.calendar(), rules.priceOf(request.planType()),
            rules.deposit(), rules.paymentValidity(), now));
        LOG.info("{} plan {} for user {} with bike {}, waiting for payment", plan.getPlanType(), plan.getId(), userId,
            plan.getBikeId());
        return SubscriptionResponse.pendingPayment(PlanResponse.of(plan, bike.get().frameNumber()));
    }

    /**
     * Pays the caller's plan: one authorisation of the price and the deposit (SCRUM-52, BR-14). A decline leaves the
     * plan waiting, and no answer is answered with "try again later" while the attempt keeps its key (BR-25).
     */
    public PlanResponse pay(String email, String planId) {
        ChargeStep step = checkout.beginCharge(email, planId);
        ChargeOutcome outcome = payments.send(step);
        RentalPlan plan = checkout.settleCharge(step.paymentId(), outcome);
        return switch (outcome) {
            case AUTHORISED -> responseOf(plan);
            case DECLINED -> throw new BusinessRuleViolationException(PaymentService.DECLINED);
            case PENDING -> throw new PaymentGatewayUnavailableException(PaymentService.NO_ANSWER);
            case FAILED -> throw new PaymentGatewayUnavailableException(PaymentService.UNAVAILABLE);
        };
    }

    /**
     * Closes the caller's plan that ended with its bike returned, and returns its deposit (SCRUM-52, BR-14); a plan
     * with unpaid fines stays open, because they are taken from the deposit first (BR-20, BR-23).
     */
    public PlanResponse close(String email, String planId) {
        PlanCheckout.Closing closing = checkout.beginRefund(email, planId);
        if (closing.refund().isEmpty()) {
            return responseOf(closing.plan());
        }
        ChargeStep refund = closing.refund().orElseThrow();
        ChargeOutcome outcome = payments.refund(refund);
        RentalPlan plan = checkout.settleRefund(refund.paymentId(), outcome);
        return switch (outcome) {
            case AUTHORISED -> responseOf(plan);
            case DECLINED -> throw new BusinessRuleViolationException(REFUND_DECLINED);
            case PENDING -> throw new PaymentGatewayUnavailableException(PaymentService.NO_ANSWER);
            case FAILED -> throw new PaymentGatewayUnavailableException(PaymentService.UNAVAILABLE);
        };
    }

    /** The user's active plan of this bike, if they hold one: they ride it without a reservation (BR-13). */
    @Transactional(readOnly = true)
    public Optional<ActivePlan> activePlanOf(String userId, String bikeId) {
        return planRepository.findByUserIdAndBikeIdAndStatus(userId, bikeId, PlanStatus.ACTIVE)
            .map(plan -> new ActivePlan(plan.getId(),
                plan.getEndDate().plusDays(1).atStartOfDay(rules.timeZone()).toInstant()));
    }

    /** The caller's waiting-list requests, the latest first, with the position of the one still waiting. */
    @Transactional(readOnly = true)
    public List<WaitingRequestResponse> listOwnRequests(String email) {
        return waitingList.findByUserIdOrderByRequestedAtDesc(users.idOf(email)).stream()
            .map(request -> WaitingRequestResponse.of(request,
                request.getStatus() == WaitingStatus.WAITING ? positionOf(request) : null))
            .toList();
    }

    /** The place of a waiting request among those for the same bike type, from 1 (BR-17). */
    private long positionOf(WaitingListRequest request) {
        return waitingList.countAhead(request.getBikeType(), request.getRequestedAt(), request.getId()) + 1;
    }

    /** The caller's plans, the latest first. */
    @Transactional(readOnly = true)
    public List<PlanResponse> listOwn(String email) {
        return planRepository.findByUserIdOrderByCreatedAtDesc(users.idOf(email)).stream()
            .map(this::responseOf)
            .toList();
    }

    private PlanResponse responseOf(RentalPlan plan) {
        return PlanResponse.of(plan, bikes.get(plan.getBikeId()).frameNumber());
    }
}
