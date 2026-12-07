package pt.ua.tqs.omnicampus.payments.application;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Charges the fines that were never sent to the gateway (SCRUM-61, SLO6): a fine created just before a crash, or
 * while the gateway was down, is picked up within a minute instead of waiting for the user to pay it.
 */
@Component
public class PaymentSweeper {

    private final PaymentService payments;

    public PaymentSweeper(PaymentService payments) {
        this.payments = payments;
    }

    @Scheduled(fixedDelayString = "${app.payments.sweep-interval:60s}",
        initialDelayString = "${app.payments.sweep-interval:60s}")
    public void chargeOutstandingFines() {
        payments.chargeOutstandingFines();
    }
}
