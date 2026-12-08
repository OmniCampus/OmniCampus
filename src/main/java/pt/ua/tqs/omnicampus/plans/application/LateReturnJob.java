package pt.ua.tqs.omnicampus.plans.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The daily job of BR-20: it only calls the late-return service, so a test advances the clock and calls that. Each
 * plan is fined in its own transaction, so one that fails is left for the next run and never stops the others.
 */
@Component
public class LateReturnJob {

    private static final Logger LOG = LoggerFactory.getLogger(LateReturnJob.class);

    private final LateReturnService lateReturns;

    public LateReturnJob(LateReturnService lateReturns) {
        this.lateReturns = lateReturns;
    }

    /** Runs after midnight, so a plan whose last day was yesterday is already due back. */
    @Scheduled(cron = "0 0 1 * * *")
    public void run() {
        applyLateReturnFines();
    }

    /** Fines each plan bike still out; returns how many were fined. */
    public int applyLateReturnFines() {
        int fined = 0;
        for (String planId : lateReturns.dueForReturn()) {
            try {
                if (lateReturns.fineLateReturn(planId)) {
                    fined++;
                }
            } catch (RuntimeException e) {
                // For instance the plan closed while the job ran; the next run tries this plan again.
                LOG.warn("late-return fine of plan {} deferred to its next run: {}", planId, e.getMessage());
            }
        }
        return fined;
    }
}
