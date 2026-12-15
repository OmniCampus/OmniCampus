package pt.ua.tqs.omnicampus.payments.infrastructure;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import pt.ua.tqs.omnicampus.payments.application.ChargeOutcome;
import pt.ua.tqs.omnicampus.payments.application.GatewayResult;
import pt.ua.tqs.omnicampus.payments.application.PaymentGateway;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayException;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayTimeoutException;
import pt.ua.tqs.omnicampus.payments.application.RegisteredCard;

/**
 * The in-memory payment gateway used by local development and tests until Stripe test mode is configured. The card
 * token decides the answer: {@code tok_declined} is declined, {@code tok_timeout_once} is charged but not answered,
 * {@code tok_unavailable} fails before taking the charge, and any other card is authorised. A repeated key answers
 * as the first time.
 */
public class SimulatedPaymentGateway implements PaymentGateway {

    public static final String DECLINED_CARD = "tok_declined";
    public static final String TIMEOUT_ONCE_CARD = "tok_timeout_once";
    public static final String UNAVAILABLE_CARD = "tok_unavailable";

    private final Map<String, ChargeOutcome> answered = new ConcurrentHashMap<>();

    @Override
    public RegisteredCard registerCard(String userId, String customerId, String cardToken) {
        return new RegisteredCard(customerId, cardToken);
    }

    @Override
    public synchronized GatewayResult charge(String customerId, String cardToken, BigDecimal amount,
                                             String idempotencyKey) {
        ChargeOutcome previous = answered.get(idempotencyKey);
        if (previous != null) {
            return GatewayResult.of(previous);
        }
        if (DECLINED_CARD.equals(cardToken)) {
            return GatewayResult.of(answer(idempotencyKey, ChargeOutcome.DECLINED));
        }
        if (UNAVAILABLE_CARD.equals(cardToken)) {
            throw new PaymentGatewayException("payment gateway unavailable");
        }
        if (TIMEOUT_ONCE_CARD.equals(cardToken)) {
            answer(idempotencyKey, ChargeOutcome.AUTHORISED);
            throw new PaymentGatewayTimeoutException();
        }
        return GatewayResult.of(answer(idempotencyKey, ChargeOutcome.AUTHORISED));
    }

    @Override
    public GatewayResult status(String customerId, String cardToken, BigDecimal amount, String idempotencyKey) {
        return GatewayResult.of(answered.getOrDefault(idempotencyKey, ChargeOutcome.PENDING));
    }

    @Override
    public GatewayResult refund(String chargeReference, String cardToken, BigDecimal amount, String idempotencyKey) {
        return charge(null, cardToken, amount, idempotencyKey);
    }

    @Override
    public GatewayResult statusRefund(String chargeReference, String cardToken, BigDecimal amount,
                                      String idempotencyKey) {
        return status(null, cardToken, amount, idempotencyKey);
    }

    private ChargeOutcome answer(String idempotencyKey, ChargeOutcome outcome) {
        answered.put(idempotencyKey, outcome);
        return outcome;
    }
}
