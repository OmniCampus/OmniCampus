package pt.ua.tqs.omnicampus.payments.application;

/** The payment gateway failed before taking the charge, so the fine can be charged again (SCRUM-61). */
public class PaymentGatewayException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public PaymentGatewayException(String message) {
        super(message);
    }

    public PaymentGatewayException(String message, Throwable cause) {
        super(message, cause);
    }
}
