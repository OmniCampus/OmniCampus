package pt.ua.tqs.omnicampus.payments.domain;

/** The payment gateway could not take the charge, so the fine is still unpaid (SCRUM-61). */
public class PaymentGatewayUnavailableException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public PaymentGatewayUnavailableException(String message) {
        super(message);
    }
}
