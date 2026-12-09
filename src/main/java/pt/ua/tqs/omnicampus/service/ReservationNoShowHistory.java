package pt.ua.tqs.omnicampus.service;

import java.time.Clock;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.ReservationStatus;
import pt.ua.tqs.omnicampus.payments.application.FineRules;
import pt.ua.tqs.omnicampus.payments.application.NoShowHistory;
import pt.ua.tqs.omnicampus.repository.ReservationRepository;

/** BR-21: the user's no-shows in the fine window, counted by the reservations module for the payments one (SCRUM-59). */
@Component
public class ReservationNoShowHistory implements NoShowHistory {

    private final ReservationRepository reservations;
    private final FineRules rules;
    private final Clock clock;

    public ReservationNoShowHistory(ReservationRepository reservations, FineRules rules, Clock clock) {
        this.reservations = reservations;
        this.rules = rules;
        this.clock = clock;
    }

    // shortcut: the window is a fine rule until SCRUM-84's PolicyService owns it (BR-33).
    @Override
    @Transactional(readOnly = true)
    public long countInWindow(String userId) {
        return reservations.countByUserIdAndStatusAndStartAtGreaterThanEqual(userId, ReservationStatus.NO_SHOW,
            clock.instant().minus(rules.noShowWindow()));
    }
}
