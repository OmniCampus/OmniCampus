package pt.ua.tqs.omnicampus.payments.application;

import java.math.BigDecimal;

/**
 * The port to the external payment gateway (SCRUM-61, BR-25). The policy of the port: every call has the deadline of
 * {@link PaymentSettings#timeout()}; a call that fails before the gateway takes the charge is retried with the same
 * idempotency key up to {@link PaymentSettings#attempts()} times; a call that gets no answer is never repeated,
 * because the charge may have been made, and is reconciled with {@link #status} instead.
 */
public interface PaymentGateway {

    /**
     * Validates and attaches the card token to the user's gateway customer, returning the references stored for
     * later charges. A token from the simulated gateway has no customer id. The demo token registers Stripe's test
     * PaymentMethod instead of sending a card number.
     *
     * @throws PaymentCardRefusedException if the gateway or the bank refuses this card
     * @throws PaymentGatewayTimeoutException if the gateway does not answer in time
     * @throws PaymentGatewayException if the gateway fails for a reason that is not the card
     */
    RegisteredCard registerCard(String userId, String customerId, String cardToken);

    /**
     * Charges {@code amount} EUR to the card the gateway knows by {@code cardToken}.
     *
     * @throws PaymentGatewayTimeoutException if the gateway does not answer in time; the charge may have been made
     * @throws PaymentGatewayException if the gateway fails before taking the charge, the charge was not made
     */
    GatewayResult charge(String customerId, String cardToken, BigDecimal amount, String idempotencyKey);

    /**
     * The answer of an attempt already sent: AUTHORISED, DECLINED, or PENDING while not settled. With a stored
     * {@code paymentReference} it retrieves that PaymentIntent; without one it resends the same idempotent create.
     */
    GatewayResult status(String customerId, String cardToken, BigDecimal amount, String idempotencyKey,
                         String paymentReference);

    /**
     * Returns {@code amount} EUR of a charge to the card (SCRUM-52, BR-14). It carries its own idempotency key, so a
     * refund is never made twice (BR-25).
     *
     * @throws PaymentGatewayTimeoutException if the gateway does not answer in time; the refund may have been made
     * @throws PaymentGatewayException if the gateway fails before taking the refund; it was not made
     */
    GatewayResult refund(String chargeReference, String cardToken, BigDecimal amount, String idempotencyKey);

    /**
     * The answer of a refund already sent (BR-25): retrieves the stored refund reference when there is one, otherwise
     * resends the same idempotent create.
     */
    GatewayResult statusRefund(String chargeReference, String cardToken, BigDecimal amount, String idempotencyKey,
                               String paymentReference);
}
