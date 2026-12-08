package pt.ua.tqs.omnicampus.plans.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * BR-14: an unpaid plan holds its bike only until its payment deadline (US-12). Each one expires in its own
 * transaction, so one that fails is left for the next run and never stops the others.
 */
@Component
public class PlanPaymentExpiryJob {

    private static final Logger LOG = LoggerFactory.getLogger(PlanPaymentExpiryJob.class);

    private final PlanCheckout checkout;

    public PlanPaymentExpiryJob(PlanCheckout checkout) {
        this.checkout = checkout;
    }

    @Scheduled(fixedDelayString = "${app.plans.payment-check:1m}",
        initialDelayString = "${app.plans.payment-check:1m}")
    public void run() {
        int expired = expireUnpaidPlans();
        if (expired > 0) {
            LOG.info("{} unpaid plans expired and freed their bikes", expired);
        }
    }

    /** Expires each unpaid plan past its deadline; returns how many expired. */
    public int expireUnpaidPlans() {
        int expired = 0;
        for (String planId : checkout.overdueUnpaid()) {
            try {
                if (checkout.expireUnpaid(planId)) {
                    expired++;
                }
            } catch (RuntimeException e) {
                // For instance the plan was paid meanwhile; the next run checks it again.
                LOG.warn("expiry of unpaid plan {} deferred to its next run: {}", planId, e.getMessage());
            }
        }
        return expired;
    }
}
