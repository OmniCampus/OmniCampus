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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.OfferAccessDeniedException;
import pt.ua.tqs.omnicampus.domain.PlanBikeFreed;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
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
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;
import pt.ua.tqs.omnicampus.plans.domain.WaitingListRequest;
import pt.ua.tqs.omnicampus.plans.domain.WaitingRequestAccessDeniedException;
import pt.ua.tqs.omnicampus.plans.domain.WaitingStatus;
import pt.ua.tqs.omnicampus.plans.infrastructure.RentalPlanRepository;
import pt.ua.tqs.omnicampus.plans.infrastructure.WaitingListRepository;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;
import pt.ua.tqs.omnicampus.service.BikeService;
import pt.ua.tqs.omnicampus.service.PriorityClaimService;
import pt.ua.tqs.omnicampus.service.ReservationService;
import pt.ua.tqs.omnicampus.service.UserService;

/** Rental plans (plans module): BR-11 through the calendar, BR-12 here, BR-13 through the fleet, BR-14 with payment. */
@Service
public class PlanService {

    public static final String ACTIVE_PLAN = "user already has an active plan or waiting request";
    public static final String OFFER_NOT_FOUND = "offer not found";
    private static final String REQUEST_NOT_FOUND = "waiting-list request not found";
    public static final String REFUND_DECLINED = "deposit refund declined";
    public static final String HIGHER_PRIORITY_WAITING =
        "an applicant with a higher priority is waiting for this bike type";
    /** The states that hold a bike and the user's place, so a second plan is refused (BR-12). */
    static final Set<PlanStatus> HOLDING = EnumSet.of(PlanStatus.PENDING_PAYMENT, PlanStatus.ACTIVE);
    /** The requests that still hold the user's place in the list (BR-12). */
    static final Set<WaitingStatus> OPEN_REQUESTS = EnumSet.of(WaitingStatus.WAITING, WaitingStatus.OFFERED);
    private static final Logger LOG = LoggerFactory.getLogger(PlanService.class);

    private final RentalPlanRepository planRepository;
    private final WaitingListRepository waitingList;
    private final BikeService bikes;
    private final UserService users;
    private final FineService fines;
    private final ReservationService reservations;
    private final PriorityClaimService claims;
    private final PolicyService policy;
    private final PlanCheckout checkout;
    private final PaymentService payments;
    private final Clock clock;

    public PlanService(RentalPlanRepository planRepository, WaitingListRepository waitingList, BikeService bikes,
                       UserService users, FineService fines, ReservationService reservations,
                       PriorityClaimService claims, PolicyService policy, PlanCheckout checkout, PaymentService payments,
                       Clock clock) {
        this.planRepository = planRepository;
        this.waitingList = waitingList;
        this.bikes = bikes;
        this.users = users;
        this.fines = fines;
        this.reservations = reservations;
        this.claims = claims;
        this.policy = policy;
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
        // An overdue reservation expires as a no-show here, before the fine check, so a third no-show blocks the plan.
        reservations.confirmedOf(userId);
        // BR-23: the same check refuses a plan and a place in the waiting list.
        fines.requireNoUnpaidFines(userId);
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, policy.timeZone());
        // Checked before a bike is held: a date outside the calendar is refused for everyone.
        policy.calendar().endOf(request.planType(), today);
        // While anyone waits for the type, a free plan bike is theirs first: the newcomer joins the list (BR-17).
        boolean othersWait = waitingList.existsByBikeTypeAndStatus(request.bikeType(), WaitingStatus.WAITING);
        Optional<BikeResponse> bike = othersWait ? Optional.empty() : bikes.holdFreePlanBike(request.bikeType());
        if (bike.isEmpty()) {
            WaitingListRequest waiting = waitingList.save(WaitingListRequest.join(UUID.randomUUID().toString(), userId,
                request.planType(), request.bikeType(), claims.tierOf(userId), now));
            waitingList.flush();
            LOG.info("no free {} plan bike for user {}: joins the waiting list", request.bikeType(), userId);
            if (othersWait) {
                // A free plan bike whose offer was lost goes to the head of the list now, not when the next one is freed.
                offerFreePlanBikes(request.bikeType());
            }
            Long position = waiting.getStatus() == WaitingStatus.WAITING ? positionOf(waiting) : null;
            return SubscriptionResponse.waiting(WaitingRequestResponse.of(waiting, position));
        }
        RentalPlan plan = holdPlan(userId, bike.get(), request.planType(), today, now);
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
     * Closes the caller's plan with its bike returned, at its end or early (SCRUM-53, BR-15). The price is never
     * refunded; the deposit, less its late-return fines (BR-20), is held until the operator inspects the bike
     * (SCRUM-60, BR-22). A plan with other unpaid fines stays open (BR-23).
     */
    public PlanResponse close(String email, String planId) {
        return responseOf(checkout.closeReturned(email, planId));
    }

    /**
     * Inspects the return of the bike's latest closed plan (SCRUM-60, BR-22): damage is fined from the deposit first
     * and what is left of it is refunded once (BR-25). Empty when no plan of the bike waits for an inspection. A
     * declined refund leaves the deposit held; inspecting again retries the refund without fining twice.
     */
    public Optional<PlanCheckout.Inspection> inspectReturn(String bikeId, List<PlanCheckout.Damage> damage) {
        Optional<PlanCheckout.Inspection> begun = checkout.beginInspection(bikeId, damage);
        if (begun.isEmpty() || begun.get().refund().isEmpty()) {
            return begun;
        }
        PlanCheckout.Inspection inspection = begun.get();
        ChargeStep refund = inspection.refund().orElseThrow();
        ChargeOutcome outcome = payments.refund(refund);
        RentalPlan plan = checkout.settleRefund(refund.paymentId(), outcome);
        return switch (outcome) {
            case AUTHORISED -> Optional.of(new PlanCheckout.Inspection(plan, inspection.fines(), Optional.empty()));
            case DECLINED -> throw new BusinessRuleViolationException(REFUND_DECLINED);
            case PENDING -> throw new PaymentGatewayUnavailableException(PaymentService.NO_ANSWER);
            case FAILED -> throw new PaymentGatewayUnavailableException(PaymentService.UNAVAILABLE);
        };
    }

    /**
     * Renews the caller's plan for another period of its type, from the day after its last day (SCRUM-53, BR-15): only
     * in its last days (the renewal-window rule, 7 by default) and only if no applicant with a higher priority waits
     * for the bike type. The price of the new period is charged once (BR-25); the deposit stays held. A decline leaves
     * the plan ending on its day.
     */
    public PlanResponse renew(String email, String planId) {
        int windowDays = policy.renewalWindowDays();
        RentalPlan plan = checkout.renewable(email, planId, windowDays);
        BikeType type = bikes.get(plan.getBikeId()).type();
        int holderTier = claims.tierOf(plan.getUserId()).rank();
        if (waitingList.existsByBikeTypeAndStatusAndPriorityTierLessThan(type, WaitingStatus.WAITING, holderTier)) {
            throw new BusinessRuleViolationException(HIGHER_PRIORITY_WAITING);
        }
        LocalDate newEnd = policy.calendar().endOf(plan.getPlanType(), plan.getEndDate().plusDays(1));
        ChargeStep step = checkout.beginRenewal(email, planId, policy.planPrice(plan.getPlanType()), windowDays);
        ChargeOutcome outcome = payments.send(step);
        RentalPlan renewed = checkout.settleRenewal(step.paymentId(), outcome, newEnd);
        return switch (outcome) {
            case AUTHORISED -> responseOf(renewed);
            case DECLINED -> throw new BusinessRuleViolationException(PaymentService.DECLINED);
            case PENDING -> throw new PaymentGatewayUnavailableException(PaymentService.NO_ANSWER);
            case FAILED -> throw new PaymentGatewayUnavailableException(PaymentService.UNAVAILABLE);
        };
    }

    /**
     * The user's active plan of this bike, if they hold one and it has not ended: they ride it without a reservation
     * (BR-13). An ended plan still waits for its close or late-return fine, but it can no longer start a ride.
     */
    @Transactional(readOnly = true)
    public Optional<ActivePlan> activePlanOf(String userId, String bikeId) {
        Instant now = clock.instant();
        return planRepository.findByUserIdAndBikeIdAndStatus(userId, bikeId, PlanStatus.ACTIVE)
            .map(plan -> new ActivePlan(plan.getId(), plan.dueAt(policy.timeZone())))
            .filter(plan -> plan.endsAt().isAfter(now));
    }

    /** Whether the bike is held for a plan of the user: awaiting payment, active or past its last day (SCRUM-75). */
    @Transactional(readOnly = true)
    public boolean holdsBike(String userId, String bikeId) {
        return planRepository.existsByUserIdAndBikeIdAndStatusIn(userId, bikeId,
            List.of(PlanStatus.PENDING_PAYMENT, PlanStatus.ACTIVE, PlanStatus.NOT_RETURNED));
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
        return waitingList.countAhead(request.getBikeType(), request.getPriorityTier().rank(),
            request.getRequestedAt(), request.getId()) + 1;
    }

    /**
     * Offers a plan bike that became free to the waiting list (SCRUM-55). It runs after the transaction that freed the
     * bike commits, in its own transaction; if it fails, the periodic sweep or the next request offers the bike.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void offerFreedBike(PlanBikeFreed freed) {
        offerFreePlanBikes(freed.bikeType());
    }

    /**
     * Offers every free plan bike of this type to the requests waiting for it, in the order of tier, then time
     * (BR-17), holding each bike for its applicant, until the bikes or the requests run out; returns how many offers
     * were made. Offers whose 48 hours are over end first, so their bikes go to the next applicant (BR-18). Requests
     * and bikes are locked and skipped when locked, so concurrent runs never offer one bike twice or give one request
     * two bikes.
     */
    @Transactional
    public int offerFreePlanBikes(BikeType type) {
        expireOffers(type);
        int offers = 0;
        Instant expiresAt = clock.instant().plus(policy.offerValidity());
        Optional<WaitingListRequest> next = waitingList.findNextForUpdate(type.name());
        while (next.isPresent()) {
            Optional<BikeResponse> bike = bikes.holdFreePlanBike(type);
            if (bike.isEmpty()) {
                break;
            }
            WaitingListRequest request = next.get();
            request.offer(bike.get().id(), expiresAt);
            waitingList.save(request);
            waitingList.flush();
            offers++;
            LOG.info("plan bike {} offered to waiting request {} (tier {})", bike.get().id(), request.getId(),
                request.getPriorityTier().rank());
            next = waitingList.findNextForUpdate(type.name());
        }
        return offers;
    }

    /**
     * Ends the offers of this bike type whose validity is over (BR-18): each request is EXPIRED and its bike released,
     * so the offers that follow hand it to the next applicant.
     */
    private void expireOffers(BikeType type) {
        for (WaitingListRequest stale : waitingList.findExpiredOffersForUpdate(type.name(), clock.instant())) {
            String bikeId = stale.getOfferedBikeId();
            stale.expire();
            waitingList.save(stale);
            bikes.releasePlanHold(bikeId);
            LOG.info("offer of bike {} to waiting request {} expired", bikeId, stale.getId());
        }
    }

    /**
     * The caller accepts their offer: the plan is held for its payment (BR-14, SCRUM-52) and the request leaves the
     * list. The row is locked, so a decline or the sweep racing this answer finds the offer taken.
     */
    @Transactional
    public PlanResponse acceptOffer(String email, String offerId) {
        WaitingListRequest offer = lockedOfferOf(email, offerId);
        reservations.confirmedOf(offer.getUserId());
        fines.requireNoUnpaidFines(offer.getUserId());
        Instant now = clock.instant();
        String bikeId = offer.getOfferedBikeId();
        offer.accept(now);
        LocalDate today = LocalDate.ofInstant(now, policy.timeZone());
        // Checked before the bike is taken: a date outside the calendar is refused for everyone.
        policy.calendar().endOf(offer.getPlanType(), today);
        BikeResponse bike = bikes.get(bikeId);
        RentalPlan plan = holdPlan(offer.getUserId(), bike, offer.getPlanType(), today, now);
        waitingList.save(offer);
        LOG.info("offer of bike {} accepted by user {}: {} plan {}", bikeId, offer.getUserId(), plan.getPlanType(),
            plan.getId());
        return PlanResponse.of(plan, bike.frameNumber());
    }

    /**
     * The caller declines their offer (BR-18): the request is WITHDRAWN, the bike is released and offered to the next
     * applicant now, not when the next sweep runs.
     */
    @Transactional
    public void declineOffer(String email, String offerId) {
        WaitingListRequest offer = lockedOfferOf(email, offerId);
        String bikeId = offer.getOfferedBikeId();
        offer.decline(clock.instant());
        waitingList.save(offer);
        waitingList.flush();
        bikes.releasePlanHold(bikeId);
        LOG.info("offer of bike {} declined by user {}", bikeId, offer.getUserId());
        offerFreePlanBikes(offer.getBikeType());
    }

    /**
     * The caller leaves the waiting list (SCRUM-86): the request is WITHDRAWN and those behind it move up, because a
     * position counts only the requests still waiting. With an open offer the bike is released and offered to the next
     * applicant now (BR-18). The row is locked, so a bike freed at the same moment is not offered to who is leaving.
     */
    @Transactional
    public void withdraw(String email, String requestId) {
        WaitingListRequest request = waitingList.findByIdForUpdate(requestId)
            .orElseThrow(() -> new ResourceNotFoundException(REQUEST_NOT_FOUND));
        if (!request.getUserId().equals(users.idOf(email))) {
            throw new WaitingRequestAccessDeniedException();
        }
        String offeredBikeId = request.getOfferedBikeId();
        request.withdraw();
        waitingList.save(request);
        waitingList.flush();
        LOG.info("user {} left the waiting list (request {})", request.getUserId(), request.getId());
        if (offeredBikeId != null) {
            bikes.releasePlanHold(offeredBikeId);
            offerFreePlanBikes(request.getBikeType());
        }
    }

    /** The caller's open offer, locked so that an answer and the sweep cannot both take it, and never another's. */
    private WaitingListRequest lockedOfferOf(String email, String offerId) {
        WaitingListRequest offer = waitingList.findByIdForUpdate(offerId)
            .orElseThrow(() -> new ResourceNotFoundException(OFFER_NOT_FOUND));
        if (!offer.getUserId().equals(users.idOf(email))) {
            throw new OfferAccessDeniedException();
        }
        return offer;
    }

    /**
     * The plan that holding a bike creates, from today and with its price and deposit (BR-11, BR-13, BR-14). A free
     * bike (SCRUM-51) and an accepted offer (SCRUM-56) both come through here, so the plan waits for its payment in
     * one place.
     */
    private RentalPlan holdPlan(String userId, BikeResponse bike, PlanType planType, LocalDate today, Instant now) {
        // Refused inside this transaction, so the bike is released again when the user has no card to pay with.
        checkout.requireCard(userId);
        return planRepository.save(RentalPlan.subscribe(UUID.randomUUID().toString(), userId, bike.id(), planType,
            today, policy.calendar(), policy.planPrice(planType), policy.deposit(), policy.paymentValidity(), now));
    }

    /** The caller's plans, the latest first. */
    @Transactional(readOnly = true)
    public List<PlanResponse> listOwn(String email) {
        return planRepository.findByUserIdOrderByCreatedAtDesc(users.idOf(email)).stream()
            .map(this::responseOf)
            .toList();
    }

    private PlanResponse responseOf(RentalPlan plan) {
        LocalDate today = LocalDate.ofInstant(clock.instant(), policy.timeZone());
        boolean canRenew = plan.getStatus() == PlanStatus.ACTIVE
            && plan.inRenewalWindow(today, policy.renewalWindowDays());
        return PlanResponse.of(plan, bikes.get(plan.getBikeId()).frameNumber(), canRenew);
    }
}
