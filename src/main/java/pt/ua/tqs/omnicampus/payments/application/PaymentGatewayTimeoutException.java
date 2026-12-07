package pt.ua.tqs.omnicampus.payments.application;

/** The payment gateway did not answer in time: whether the card was charged is not known (SCRUM-61). */
public class PaymentGatewayTimeoutException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public PaymentGatewayTimeoutException() {
        super("payment gateway did not answer");
    }
}
