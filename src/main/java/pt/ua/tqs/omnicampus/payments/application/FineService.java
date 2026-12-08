package pt.ua.tqs.omnicampus.payments.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import pt.ua.tqs.omnicampus.domain.ReservationStatus;
import pt.ua.tqs.omnicampus.domain.RideEnded;
import pt.ua.tqs.omnicampus.payments.api.FineResponse;
import pt.ua.tqs.omnicampus.payments.api.NoShowStanding;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.FineStatus;
import pt.ua.tqs.omnicampus.payments.infrastructure.FineRepository;
import pt.ua.tqs.omnicampus.repository.ReservationRepository;
import pt.ua.tqs.omnicampus.service.UserService;

/** Fines (payments module): the overtime fine of a ride (BR-19), the repeated no-show (BR-21), and each user's fines. */
@Service
public class FineService {

    /** BR-23: the answer to a user with an unpaid fine (SCRUM-62). */
    public static final String UNPAID_FINES = "unpaid fines";

    private static final Logger LOG = LoggerFactory.getLogger(FineService.class);

    private final FineRepository fineRepository;
    private final FineRules rules;
    private final UserService users;
    private final ReservationRepository reservationRepository;
    private final Clock clock;

    public FineService(FineRepository fineRepository, FineRules rules, UserService users,
                       ReservationRepository reservationRepository, Clock clock) {
        this.fineRepository = fineRepository;
        this.rules = rules;
        this.users = users;
        this.reservationRepository = reservationRepository;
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
     * BR-21: when the user's last no-show is the one the window starts fining from, every one from there on costs the
     * configured amount. It runs in the transaction that expired the reservation, so a no-show is never lost; the
     * caller holds the user's lock, so two no-shows never race on the count.
     */
    public void onNoShow(String reservationId, String userId) {
        long noShowsInWindow = noShowsInWindow(userId);
        BigDecimal amount = rules.noShowFine(noShowsInWindow);
        if (amount.signum() == 0) {
            return;
        }
        fineRepository.save(Fine.noShow(UUID.randomUUID().toString(), userId, reservationId, noShowsInWindow, amount,
            clock.instant()));
        LOG.info("no-show fine of {} EUR for reservation {} of user {}", amount, reservationId, userId);
    }

    /** BR-21: the caller's no-shows in the window, and whether they have been warned already. */
    @Transactional(readOnly = true)
    public NoShowStanding noShowStanding(String email) {
        long noShowsInWindow = noShowsInWindow(users.idOf(email));
        return new NoShowStanding((int) noShowsInWindow, rules.noShowWarning(noShowsInWindow));
    }

    private long noShowsInWindow(String userId) {
        return reservationRepository.countByUserIdAndStatusAndStartAtGreaterThanEqual(userId,
            ReservationStatus.NO_SHOW, clock.instant().minus(rules.noShowWindow()));
    }

    /** The caller's fines, the latest first. */
    @Transactional(readOnly = true)
    public List<FineResponse> listOwn(String email) {
        return fineRepository.findByUserIdOrderByCreatedAtDesc(users.idOf(email)).stream()
            .map(FineResponse::of)
            .toList();
    }
}
