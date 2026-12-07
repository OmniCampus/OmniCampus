package pt.ua.tqs.omnicampus.payments.infrastructure;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import pt.ua.tqs.omnicampus.payments.application.ChargeOutcome;
import pt.ua.tqs.omnicampus.payments.application.PaymentGateway;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayTimeoutException;

/**
 * The payment gateway of the platform until a real one is contracted (SCRUM-61), as the fleet has its simulator. Like
 * the test cards of real gateways, the card token decides the answer: {@code tok_declined} is declined,
 * {@code tok_timeout_once} is charged but not answered the first time, and any other card is authorised. A repeated
 * idempotency key gets the first answer and is never charged again.
 */
@Component
public class SimulatedPaymentGateway implements PaymentGateway {

    public static final String DECLINED_CARD = "tok_declined";
    public static final String TIMEOUT_ONCE_CARD = "tok_timeout_once";

    /** A charge the gateway made. */
    public record Charge(String cardToken, BigDecimal amount, String idempotencyKey) {
    }

    private final Map<String, ChargeOutcome> answered = new HashMap<>();
    private final List<Charge> charges = new ArrayList<>();

    @Override
    public synchronized ChargeOutcome charge(String cardToken, BigDecimal amount, String idempotencyKey) {
        ChargeOutcome previous = answered.get(idempotencyKey);
        if (previous != null) {
            return previous;
        }
        if (DECLINED_CARD.equals(cardToken)) {
            answered.put(idempotencyKey, ChargeOutcome.DECLINED);
            return ChargeOutcome.DECLINED;
        }
        charges.add(new Charge(cardToken, amount, idempotencyKey));
        answered.put(idempotencyKey, ChargeOutcome.AUTHORISED);
        if (TIMEOUT_ONCE_CARD.equals(cardToken)) {
            throw new PaymentGatewayTimeoutException();
        }
        return ChargeOutcome.AUTHORISED;
    }

    /** The charges made with this idempotency key: at most one. */
    public synchronized List<Charge> chargesWith(String idempotencyKey) {
        return charges.stream().filter(c -> c.idempotencyKey().equals(idempotencyKey)).toList();
    }
}
