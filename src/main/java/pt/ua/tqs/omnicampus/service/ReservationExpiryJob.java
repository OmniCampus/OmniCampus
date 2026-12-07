package pt.ua.tqs.omnicampus.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The no-show check (SCRUM-48, BR-09): every {@code app.reservations.no-show-check} it expires the reservations not
 * started within the no-show time and releases their bikes. Each one expires in its own transaction, so one that
 * fails is left for the next run and never stops the others.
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
        int expired = expireNoShows();
        if (expired > 0) {
            LOG.info("{} reservations expired as no-shows", expired);
        }
    }

    /** Expires each overdue reservation; returns how many expired. */
    public int expireNoShows() {
        int expired = 0;
        for (String id : reservations.overdueNoShows()) {
            try {
                if (reservations.expireNoShow(id)) {
                    expired++;
                }
            } catch (RuntimeException e) {
                // For instance a bike changed while the check ran; the next run tries this reservation again.
                LOG.warn("no-show check of reservation {} deferred to its next run: {}", id, e.getMessage());
            }
        }
        return expired;
    }
}
