package pt.ua.tqs.omnicampus.payments.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.NoShowRecorded;
import pt.ua.tqs.omnicampus.domain.RideEnded;
import pt.ua.tqs.omnicampus.payments.api.FineResponse;
import pt.ua.tqs.omnicampus.payments.api.NoShowStanding;
import pt.ua.tqs.omnicampus.payments.domain.DamageSplit;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.FineCreated;
import pt.ua.tqs.omnicampus.payments.domain.FineStatus;
import pt.ua.tqs.omnicampus.payments.domain.FineType;
import pt.ua.tqs.omnicampus.payments.infrastructure.FineRepository;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;
import pt.ua.tqs.omnicampus.service.UserService;

/**
 * Fines (payments module): the overtime fine of a ride (BR-19), the repeated no-show (BR-21), the late-return fine of
 * a plan (BR-20) and each user's fines.
 */
@Service
public class FineService {

    /** BR-23: the answer to a user with an unpaid fine (SCRUM-62). */
    public static final String UNPAID_FINES = "unpaid fines";

    /** A fine still owed, also while its contest is under review (BR-24). */
    private static final Set<FineStatus> OWED = EnumSet.of(FineStatus.UNPAID, FineStatus.CONTESTED);

    private static final Logger LOG = LoggerFactory.getLogger(FineService.class);

    private final FineRepository fineRepository;
    private final PolicyService policy;
    private final UserService users;
    private final ApplicationEventPublisher events;
    private final NoShowHistory noShows;
    private final Clock clock;

    public FineService(FineRepository fineRepository, PolicyService policy, UserService users,
                       ApplicationEventPublisher events, NoShowHistory noShows, Clock clock) {
        this.fineRepository = fineRepository;
        this.policy = policy;
        this.users = users;
        this.events = events;
        this.noShows = noShows;
        this.clock = clock;
    }

    /**
     * Fines a ride that ended with overtime (BR-19). It runs in the transaction that ended the ride, just before it
     * commits, so a ride never ends without its fine; the fine is published so that it is charged once it exists.
     */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onRideEnded(RideEnded event) {
        BigDecimal amount = policy.overtimeFineAmount(event.overtimeMinutes());
        if (amount.signum() == 0) {
            return;
        }
        Fine fine = fineRepository.save(Fine.overtime(UUID.randomUUID().toString(), event.userId(), event.rideId(),
            event.overtimeMinutes(), amount, clock.instant()));
        events.publishEvent(new FineCreated(fine.getId()));
        LOG.info("overtime fine of {} EUR for ride {} of user {}", amount, event.rideId(), event.userId());
    }

    /**
     * BR-21: when the user's last no-show is the one the window starts fining from, every one from there on costs the
     * configured amount. It runs in the transaction that expired the reservation, so a no-show is never lost; the
     * reservations module counted the no-shows and put the count in the event.
     */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onNoShowRecorded(NoShowRecorded event) {
        BigDecimal amount = policy.noShowFine(event.noShowsInWindow());
        if (amount.signum() == 0) {
            return;
        }
        fineRepository.save(Fine.noShow(UUID.randomUUID().toString(), event.userId(), event.reservationId(),
            event.noShowsInWindow(), amount, clock.instant()));
        LOG.info("no-show fine of {} EUR for reservation {} of user {}", amount, event.reservationId(),
            event.userId());
    }

    /**
     * BR-20: the user's late-return fines still unpaid, which a plan close takes from the deposit. One under review is
     * taken too, because the deposit is settled now; if its contest is accepted later, it is refunded (BR-24).
     */
    @Transactional
    public List<Fine> unpaidLateReturns(String userId) {
        return fineRepository.findByUserIdAndTypeAndStatusIn(userId, FineType.LATE_RETURN, OWED);
    }

    /** Whether the user owes a fine that is not a late-return one, so the plan cannot be closed on its deposit. */
    @Transactional(readOnly = true)
    public boolean hasOtherUnpaidFines(String userId) {
        return fineRepository.existsByUserIdAndStatusAndTypeNot(userId, FineStatus.UNPAID, FineType.LATE_RETURN);
    }

    /**
     * BR-23: a user with an unpaid fine cannot reserve, start a ride, subscribe to a plan or join the waiting list.
     * The one place of the rule, called by each operation when it starts, so a ride in progress is never interrupted.
     */
    @Transactional(readOnly = true)
    public void requireNoUnpaidFines(String userId) {
        if (fineRepository.existsByUserIdAndStatus(userId, FineStatus.UNPAID)) {
            throw new BusinessRuleViolationException(UNPAID_FINES);
        }
    }

    /**
     * Records the late-return fine of a plan (BR-20), or keeps the one of a previous daily run up to date: a plan has
     * one late-return fine however often the job runs. A fine already paid or cancelled is never repriced. The amount is taken from
     * the plan's deposit when the plan closes, never charged to the card (SCRUM-52).
     */
    @Transactional
    public void recordLateReturn(String planId, String userId, long daysLate, BigDecimal amount) {
        Optional<Fine> existing = fineRepository.findByPlanIdAndType(planId, FineType.LATE_RETURN);
        if (existing.isPresent()) {
            if (OWED.contains(existing.get().getStatus())) {
                existing.get().repriceLateReturn(daysLate, amount);
            }
            return;
        }
        fineRepository.save(Fine.lateReturn(UUID.randomUUID().toString(), userId, planId, daysLate, amount,
            clock.instant()));
        LOG.info("late-return fine of {} EUR for plan {} after {} days", amount, planId, daysLate);
    }

    /** BR-20: after 30 days the forfeited deposit settles the capped late-return fine of the plan. */
    @Transactional
    public void settleLateReturnFromDeposit(String planId) {
        fineRepository.findByPlanIdAndType(planId, FineType.LATE_RETURN)
            .filter(fine -> OWED.contains(fine.getStatus()))
            .ifPresent(Fine::markPaid);
    }

    /**
     * Records a damage found at an inspection (SCRUM-60, BR-22): the part paid from the plan's deposit, already paid,
     * and the part charged to the user, unpaid. Returns the fines recorded, one or two.
     */
    @Transactional
    public List<Fine> recordDamage(String userId, String rideId, String planId, String item, DamageSplit split) {
        List<Fine> recorded = new ArrayList<>();
        if (split.fromDeposit().signum() > 0) {
            recorded.add(fineRepository.save(Fine.damage(UUID.randomUUID().toString(), userId, rideId, planId, item,
                split.fromDeposit(), true, clock.instant())));
        }
        if (split.charged().signum() > 0) {
            recorded.add(fineRepository.save(Fine.damage(UUID.randomUUID().toString(), userId, rideId, planId, item,
                split.charged(), false, clock.instant())));
        }
        LOG.info("damage fine of {} EUR for user {}", split.fromDeposit().add(split.charged()), userId);
        return recorded;
    }

    /**
     * What the late-return fine of the plan took from its deposit when the plan closed (BR-20), also after a contest
     * gave it back to the card, so the same amount never returns with the deposit too.
     */
    @Transactional(readOnly = true)
    public BigDecimal lateReturnTakenFrom(String planId) {
        return fineRepository.findByPlanIdAndType(planId, FineType.LATE_RETURN)
            .filter(fine -> fine.wasTaken()).map(Fine::getAmount).orElse(BigDecimal.ZERO);
    }

    /** The damage fines recorded for the plan (SCRUM-60). */
    @Transactional(readOnly = true)
    public List<Fine> damageOf(String planId) {
        return fineRepository.findByPlanIdAndTypeOrderByCreatedAtAscIdAsc(planId, FineType.DAMAGE);
    }

    /** Whether a damage of the ride was already fined (SCRUM-60). */
    @Transactional(readOnly = true)
    public boolean hasDamageOfRide(String rideId) {
        return fineRepository.existsByRideIdAndType(rideId, FineType.DAMAGE);
    }

    /** BR-21: the caller's no-shows in the window, and whether they have been warned already. */
    @Transactional(readOnly = true)
    public NoShowStanding noShowStanding(String email) {
        long noShowsInWindow = noShows.countInWindow(users.idOf(email));
        return new NoShowStanding((int) noShowsInWindow, policy.noShowWarning(noShowsInWindow));
    }

    /** The caller's fines, the latest first, and whether they can still contest each one (BR-24). */
    @Transactional(readOnly = true)
    public List<FineResponse> listOwn(String email) {
        Instant now = clock.instant();
        Duration window = policy.contestWindow();
        return fineRepository.findByUserIdOrderByCreatedAtDesc(users.idOf(email)).stream()
            .map(fine -> FineResponse.of(fine, fine.isContestable(now, window)))
            .toList();
    }
}
