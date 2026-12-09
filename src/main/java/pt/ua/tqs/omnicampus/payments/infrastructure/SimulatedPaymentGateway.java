package pt.ua.tqs.omnicampus.payments.infrastructure;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import pt.ua.tqs.omnicampus.payments.application.ChargeOutcome;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayException;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayTimeoutException;

/**
 * The payment gateway of the platform until a real one is contracted (SCRUM-61), as the fleet has its simulator. Like
 * the test cards of real gateways, the card token decides the answer: {@code tok_declined} is declined,
 * {@code tok_timeout_once} is charged but not answered, {@code tok_unavailable} fails before taking the charge, and
 * any other card is authorised. A repeated key answers as the first time.
 */
@Component
public class SimulatedPaymentGateway {

    public static final String DECLINED_CARD = "tok_declined";
    public static final String TIMEOUT_ONCE_CARD = "tok_timeout_once";
    public static final String UNAVAILABLE_CARD = "tok_unavailable";

    private final Map<String, ChargeOutcome> answered = new ConcurrentHashMap<>();

    public synchronized ChargeOutcome charge(String cardToken, BigDecimal amount, String idempotencyKey) {
        ChargeOutcome previous = answered.get(idempotencyKey);
        if (previous != null) {
            return previous;
        }
        if (DECLINED_CARD.equals(cardToken)) {
            return answer(idempotencyKey, ChargeOutcome.DECLINED);
        }
        if (UNAVAILABLE_CARD.equals(cardToken)) {
            throw new PaymentGatewayException("payment gateway unavailable");
        }
        if (TIMEOUT_ONCE_CARD.equals(cardToken)) {
            answer(idempotencyKey, ChargeOutcome.AUTHORISED);
            throw new PaymentGatewayTimeoutException();
        }
        return answer(idempotencyKey, ChargeOutcome.AUTHORISED);
    }

    /** The answer the gateway gave for a key it already saw, or PENDING while it has not settled it. */
    public ChargeOutcome status(String idempotencyKey) {
        return answered.getOrDefault(idempotencyKey, ChargeOutcome.PENDING);
    }

    /** A refund is answered like a charge: "tok_declined" is refused and any other card is refunded, once per key. */
    public ChargeOutcome refund(String cardToken, BigDecimal amount, String idempotencyKey) {
        return charge(cardToken, amount, idempotencyKey);
    }

    private ChargeOutcome answer(String idempotencyKey, ChargeOutcome outcome) {
        answered.put(idempotencyKey, outcome);
        return outcome;
    }
}
