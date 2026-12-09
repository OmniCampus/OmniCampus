package pt.ua.tqs.omnicampus.service;

import java.time.Clock;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.ReservationStatus;
import pt.ua.tqs.omnicampus.payments.application.NoShowHistory;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;
import pt.ua.tqs.omnicampus.repository.ReservationRepository;

/** BR-21: the user's no-shows in the fine window, counted by the reservations module for the payments one (SCRUM-59). */
@Component
public class ReservationNoShowHistory implements NoShowHistory {

    private final ReservationRepository reservations;
    private final PolicyService policy;
    private final Clock clock;

    public ReservationNoShowHistory(ReservationRepository reservations, PolicyService policy, Clock clock) {
        this.reservations = reservations;
        this.policy = policy;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public long countInWindow(String userId) {
        return reservations.countByUserIdAndStatusAndStartAtGreaterThanEqual(userId, ReservationStatus.NO_SHOW,
            clock.instant().minus(policy.noShowWindow()));
    }
}
