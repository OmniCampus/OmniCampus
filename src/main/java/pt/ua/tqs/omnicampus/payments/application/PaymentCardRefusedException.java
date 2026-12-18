package pt.ua.tqs.omnicampus.payments.application;

/** The gateway refused the card itself when it was registered, so the user has to correct it or use another one. */
public class PaymentCardRefusedException extends PaymentGatewayException {

    private static final long serialVersionUID = 1L;

    public PaymentCardRefusedException(String message) {
        super(message);
    }

    public PaymentCardRefusedException(String message, Throwable cause) {
        super(message, cause);
    }
}
