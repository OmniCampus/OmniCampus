package pt.ua.tqs.omnicampus.plans.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import pt.ua.tqs.omnicampus.domain.BikeType;

/**
 * Offers the free plan bikes of every type to the waiting list at a fixed interval (SCRUM-55), so that an offer lost
 * after a failure or a restart is made later instead of leaving a bike idle while requests wait (BR-17). Each type is
 * offered in its own transaction, and a failure on one type does not stop the others.
 */
@Component
public class WaitingListSweeper {

    private static final Logger LOG = LoggerFactory.getLogger(WaitingListSweeper.class);

    private final PlanService plans;

    public WaitingListSweeper(PlanService plans) {
        this.plans = plans;
    }

    @Scheduled(fixedDelayString = "${app.plans.offer-sweep-interval:PT1M}",
        initialDelayString = "${app.plans.offer-sweep-interval:PT1M}")
    public void sweep() {
        for (BikeType type : BikeType.values()) {
            try {
                int offers = plans.offerFreePlanBikes(type);
                if (offers > 0) {
                    LOG.info("waiting-list sweep: {} {} plan bikes offered", offers, type);
                }
            } catch (RuntimeException e) {
                LOG.warn("waiting-list sweep of {} plan bikes failed; retried at the next sweep", type, e);
            }
        }
    }
}
