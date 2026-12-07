package pt.ua.tqs.omnicampus.payments.application;

import java.math.BigDecimal;

/**
 * The port to the external payment gateway (SCRUM-61). A charge repeated with the same idempotency key is answered as
 * the first one and never charged twice, so a request that got no answer can be retried safely.
 */
public interface PaymentGateway {

    /**
     * Charges {@code amount} EUR to the card the gateway knows by {@code cardToken}.
     *
     * @throws PaymentGatewayTimeoutException if the gateway does not answer
     */
    ChargeOutcome charge(String cardToken, BigDecimal amount, String idempotencyKey);
}
