package pt.ua.tqs.omnicampus.service;

import java.time.Clock;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.NoShowRecorded;
import pt.ua.tqs.omnicampus.domain.Reservation;
import pt.ua.tqs.omnicampus.domain.ReservationStatus;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.ReservationRepository;

/**
 * BR-09: an overstay reservation expires as a NO_SHOW and its bike is released, in a transaction of its own so the
 * no-show and the fine of BR-21 survive a refused start or reservation (BR-23). Because the caller keeps its
 * transaction and connection while this one runs, a caller on this path uses two connections at once; that is fine
 * for our load.
 */
@Service
public class ReservationNoShowExpiry {

    private static final Logger LOG = LoggerFactory.getLogger(ReservationNoShowExpiry.class);

    private final ReservationRepository reservations;
    private final BikeRepository bikes;
    private final ReservationRules rules;
    private final PolicyService policy;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public ReservationNoShowExpiry(ReservationRepository reservations, BikeRepository bikes, ReservationRules rules,
                                   PolicyService policy, ApplicationEventPublisher events, Clock clock) {
        this.reservations = reservations;
        this.bikes = bikes;
        this.rules = rules;
        this.policy = policy;
        this.events = events;
        this.clock = clock;
    }

    /** Expires the reservation if it is overdue as a no-show; returns whether it expired. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean expire(String reservationId) {
        Reservation reservation = reservations.findByIdWithBike(reservationId)
            .orElseThrow(() -> new ResourceNotFoundException("reservation not found"));
        Instant now = clock.instant();
        if (!reservation.isOverdue(now, rules.noShowAfter())) {
            return false;
        }
        reservation.expire(now, rules.noShowAfter());
        reservations.saveAndFlush(reservation);
        bikes.saveAndFlush(reservation.getBike());
        long noShowsInWindow = reservations.countByUserIdAndStatusAndStartAtGreaterThanEqual(
            reservation.getUserId(), ReservationStatus.NO_SHOW, now.minus(policy.noShowWindow()));
        events.publishEvent(new NoShowRecorded(reservation.getId(), reservation.getUserId(), noShowsInWindow));
        LOG.info("reservation {} of user {} expired as a no-show", reservation.getId(), reservation.getUserId());
        return true;
    }
}
