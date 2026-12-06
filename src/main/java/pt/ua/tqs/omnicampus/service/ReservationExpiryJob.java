package pt.ua.tqs.omnicampus.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The no-show check (SCRUM-48, BR-09): every {@code app.reservations.no-show-check} it expires the reservations not
 * started within the no-show time and releases their bikes.
 */
@Component
public class ReservationExpiryJob {

    private static final Logger LOG = LoggerFactory.getLogger(ReservationExpiryJob.class);

    private final ReservationService reservations;

    public ReservationExpiryJob(ReservationService reservations) {
        this.reservations = reservations;
    }

    @Scheduled(fixedDelayString = "${app.reservations.no-show-check:1m}",
        initialDelayString = "${app.reservations.no-show-check:1m}")
    public void run() {
        try {
            int expired = reservations.expireNoShows();
            if (expired > 0) {
                LOG.info("{} reservations expired as no-shows", expired);
            }
        } catch (OptimisticLockingFailureException e) {
            // A bike changed while the check ran (a ride started, a ticket opened); the next run tries again.
            LOG.warn("no-show check deferred to its next run: {}", e.getMessage());
        }
    }
}
