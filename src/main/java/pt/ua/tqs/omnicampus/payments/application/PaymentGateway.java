package pt.ua.tqs.omnicampus.payments.application;

import java.math.BigDecimal;

/**
 * The port to the external payment gateway (SCRUM-61, BR-25). The policy of the port: every call has the deadline of
 * {@link PaymentSettings#timeout()}; a call that fails before the gateway takes the charge is retried with the same
 * idempotency key up to {@link PaymentSettings#attempts()} times; a call that gets no answer is never repeated,
 * because the charge may have been made, and is reconciled with {@link #status(String)} instead.
 */
public interface PaymentGateway {

    /**
     * Charges {@code amount} EUR to the card the gateway knows by {@code cardToken}.
     *
     * @throws PaymentGatewayTimeoutException if the gateway does not answer in time; the charge may have been made
     * @throws PaymentGatewayException if the gateway fails before taking the charge; the charge was not made
     */
    ChargeOutcome charge(String cardToken, BigDecimal amount, String idempotencyKey);

    /**
     * Returns {@code amount} EUR of a plan's deposit to the card the gateway knows by {@code cardToken} (SCRUM-52,
     * BR-14). It carries its own idempotency key, so a refund is never made twice (BR-25).
     *
     * @throws PaymentGatewayTimeoutException if the gateway does not answer in time; the refund may have been made
     * @throws PaymentGatewayException if the gateway fails before taking the refund; it was not made
     */
    ChargeOutcome refund(String cardToken, BigDecimal amount, String idempotencyKey);

    /** The answer the gateway gave for a key already sent: AUTHORISED, DECLINED, or PENDING while it is not settled. */
    ChargeOutcome status(String idempotencyKey);
}
