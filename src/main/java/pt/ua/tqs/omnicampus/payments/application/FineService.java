package pt.ua.tqs.omnicampus.payments.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import pt.ua.tqs.omnicampus.domain.RideEnded;
import pt.ua.tqs.omnicampus.payments.api.FineResponse;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.FineStatus;
import pt.ua.tqs.omnicampus.payments.domain.FineType;
import pt.ua.tqs.omnicampus.payments.infrastructure.FineRepository;
import pt.ua.tqs.omnicampus.service.UserService;

/** Fines (payments module): the overtime fine of a ride (BR-19), the late-return fine of a plan (BR-20) and each
 * user's fines. */
@Service
public class FineService {

    /** BR-23: the answer to a user with an unpaid fine (SCRUM-62). */
    public static final String UNPAID_FINES = "unpaid fines";

    private static final Logger LOG = LoggerFactory.getLogger(FineService.class);

    private final FineRepository fineRepository;
    private final FineRules rules;
    private final UserService users;
    private final Clock clock;

    public FineService(FineRepository fineRepository, FineRules rules, UserService users, Clock clock) {
        this.fineRepository = fineRepository;
        this.rules = rules;
        this.users = users;
        this.clock = clock;
    }

    /**
     * Fines a ride that ended with overtime (BR-19). It runs in the transaction that ended the ride, just before it
     * commits, so a ride never ends without its fine.
     */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onRideEnded(RideEnded event) {
        BigDecimal amount = rules.overtimeAmount(event.overtimeMinutes());
        if (amount.signum() == 0) {
            return;
        }
        fineRepository.save(Fine.overtime(UUID.randomUUID().toString(), event.userId(), event.rideId(),
            event.overtimeMinutes(), amount, clock.instant()));
        LOG.info("overtime fine of {} EUR for ride {} of user {}", amount, event.rideId(), event.userId());
    }

    /** Whether the user has a fine still to pay: it blocks new plans and waiting-list requests (BR-23). */
    @Transactional(readOnly = true)
    public boolean hasUnpaidFines(String userId) {
        return fineRepository.existsByUserIdAndStatus(userId, FineStatus.UNPAID);
    }

    /**
     * Records the late-return fine of a plan (BR-20), or keeps the one of a previous daily run up to date: a plan has
     * one late-return fine however often the job runs. A fine already paid is never repriced. The amount is taken from
     * the plan's deposit when the plan closes, never charged to the card (SCRUM-52).
     */
    @Transactional
    public void recordLateReturn(String planId, String userId, long daysLate, BigDecimal amount) {
        Optional<Fine> existing = fineRepository.findByPlanIdAndType(planId, FineType.LATE_RETURN);
        if (existing.isPresent()) {
            if (existing.get().getStatus() == FineStatus.UNPAID) {
                existing.get().repriceLateReturn(daysLate, amount);
            }
            return;
        }
        fineRepository.save(Fine.lateReturn(UUID.randomUUID().toString(), userId, planId, daysLate, amount,
            clock.instant()));
        LOG.info("late-return fine of {} EUR for plan {} after {} days", amount, planId, daysLate);
    }

    /** The caller's fines, the latest first. */
    @Transactional(readOnly = true)
    public List<FineResponse> listOwn(String email) {
        return fineRepository.findByUserIdOrderByCreatedAtDesc(users.idOf(email)).stream()
            .map(FineResponse::of)
            .toList();
    }
}
