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
import pt.ua.tqs.omnicampus.domain.PlanBikeFreed;
import pt.ua.tqs.omnicampus.dto.BikeResponse;
import pt.ua.tqs.omnicampus.payments.application.FineService;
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
import pt.ua.tqs.omnicampus.service.PriorityClaimService;
import pt.ua.tqs.omnicampus.service.UserService;

/** Rental plans (plans module): BR-11 through the calendar, BR-12 here, BR-13 through the fleet. */
@Service
public class PlanService {

    public static final String ACTIVE_PLAN = "user already has an active plan or waiting request";
    /** The requests that still hold the user's place in the list (BR-12). */
    static final Set<WaitingStatus> OPEN_REQUESTS = EnumSet.of(WaitingStatus.WAITING, WaitingStatus.OFFERED);
    private static final Logger LOG = LoggerFactory.getLogger(PlanService.class);

    private final RentalPlanRepository planRepository;
    private final WaitingListRepository waitingList;
    private final BikeService bikes;
    private final UserService users;
    private final FineService fines;
    private final PriorityClaimService claims;
    private final PlanRules rules;
    private final Clock clock;

    public PlanService(RentalPlanRepository planRepository, WaitingListRepository waitingList, BikeService bikes,
                       UserService users, FineService fines, PriorityClaimService claims, PlanRules rules,
                       Clock clock) {
        this.planRepository = planRepository;
        this.waitingList = waitingList;
        this.bikes = bikes;
        this.users = users;
        this.fines = fines;
        this.claims = claims;
        this.rules = rules;
        this.clock = clock;
    }

    /**
     * Subscribes the caller to a plan from today, with a free plan bike of the type held for them (BR-13); when none
     * is free, the request joins the waiting list instead. A user with an unpaid fine is refused (BR-23). The user's
     * row is locked, so concurrent requests of one user cannot give them two plans or requests (BR-12).
     */
    @Transactional
    public SubscriptionResponse subscribe(String email, SubscribeRequest request) {
        String userId = users.lockedIdOf(email);
        if (planRepository.existsByUserIdAndStatus(userId, PlanStatus.ACTIVE)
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
        RentalPlan plan = planRepository.save(RentalPlan.subscribe(UUID.randomUUID().toString(), userId,
            bike.get().id(), request.planType(), today, rules.calendar(), rules.priceOf(request.planType()), now));
        LOG.info("{} plan {} for user {} with bike {}", plan.getPlanType(), plan.getId(), userId, plan.getBikeId());
        return SubscriptionResponse.active(PlanResponse.of(plan, bike.get().frameNumber()));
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
     * were made. Requests and bikes are locked and skipped when locked, so concurrent runs never offer one bike twice
     * or give one request two bikes. Accepting the offer, declining it and its 48-hour validity are SCRUM-56.
     */
    @Transactional
    public int offerFreePlanBikes(BikeType type) {
        int offers = 0;
        Optional<WaitingListRequest> next = waitingList.findNextForUpdate(type.name());
        while (next.isPresent()) {
            Optional<BikeResponse> bike = bikes.holdFreePlanBike(type);
            if (bike.isEmpty()) {
                break;
            }
            WaitingListRequest request = next.get();
            request.offer(bike.get().id());
            waitingList.save(request);
            waitingList.flush();
            offers++;
            LOG.info("plan bike {} offered to waiting request {} (tier {})", bike.get().id(), request.getId(),
                request.getPriorityTier().rank());
            next = waitingList.findNextForUpdate(type.name());
        }
        return offers;
    }

    /** The caller's plans, the latest first. */
    @Transactional(readOnly = true)
    public List<PlanResponse> listOwn(String email) {
        return planRepository.findByUserIdOrderByCreatedAtDesc(users.idOf(email)).stream()
            .map(plan -> PlanResponse.of(plan, bikes.get(plan.getBikeId()).frameNumber()))
            .toList();
    }
}
