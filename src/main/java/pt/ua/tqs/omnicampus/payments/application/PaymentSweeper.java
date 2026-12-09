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

    /** The interval has one home, {@code app.payments.sweep-interval} in application.yml. */
    @Scheduled(fixedDelayString = "${app.payments.sweep-interval}", initialDelayString = "${app.payments.sweep-interval}")
    public void chargeOutstandingFines() {
        payments.chargeOutstandingFines();
    }
}
