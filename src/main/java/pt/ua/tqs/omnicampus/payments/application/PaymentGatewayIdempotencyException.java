package pt.ua.tqs.omnicampus.payments.application;

/**
 * The gateway refused an idempotency key already used with different parameters (BR-25). The earlier request may have
 * taken the charge, so it is unknown and must be reconciled, never treated as a failure that allows a new key.
 */
public class PaymentGatewayIdempotencyException extends PaymentGatewayException {

    private static final long serialVersionUID = 1L;

    public PaymentGatewayIdempotencyException(Throwable cause) {
        super("payment gateway rejected an idempotent request", cause);
    }
}
