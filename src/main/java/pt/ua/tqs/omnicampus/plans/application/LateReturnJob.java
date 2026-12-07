package pt.ua.tqs.omnicampus.plans.application;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** The daily job of BR-20: it only calls the late-return service, so a test advances the clock and calls that. */
@Component
public class LateReturnJob {

    private final LateReturnService lateReturns;

    public LateReturnJob(LateReturnService lateReturns) {
        this.lateReturns = lateReturns;
    }

    /** Runs after midnight, so a plan whose last day was yesterday is already due back. */
    @Scheduled(cron = "0 0 1 * * *")
    public void run() {
        lateReturns.applyLateReturnFines();
    }
}
