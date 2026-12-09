package pt.ua.tqs.omnicampus.integration;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import pt.ua.tqs.omnicampus.payments.application.ChargeOutcome;
import pt.ua.tqs.omnicampus.payments.application.PaymentGateway;

/**
 * The payment port as the tests see it (SCRUM-61, BR-25): it records what the platform asked the gateway, so a
 * scenario can check the amount charged and that a retry asked for the status instead of charging again.
 */
public final class RecordingPaymentGateway implements PaymentGateway {

    /** One call the platform made to the gateway. */
    public record Call(String operation, String cardToken, BigDecimal amount, String idempotencyKey) {
    }

    private final PaymentGateway gateway;
    private final List<Call> calls = new CopyOnWriteArrayList<>();

    public RecordingPaymentGateway(PaymentGateway gateway) {
        this.gateway = gateway;
    }

    @Override
    public ChargeOutcome charge(String cardToken, BigDecimal amount, String idempotencyKey) {
        calls.add(new Call("charge", cardToken, amount, idempotencyKey));
        return gateway.charge(cardToken, amount, idempotencyKey);
    }

    @Override
    public ChargeOutcome status(String idempotencyKey) {
        calls.add(new Call("status", null, null, idempotencyKey));
        return gateway.status(idempotencyKey);
    }

    @Override
    public ChargeOutcome refund(String cardToken, BigDecimal amount, String idempotencyKey) {
        calls.add(new Call("refund", cardToken, amount, idempotencyKey));
        return gateway.refund(cardToken, amount, idempotencyKey);
    }

    /** The charges the platform sent with this key: more than one would be a double charge (BR-25). */
    public List<Call> charges(String idempotencyKey) {
        return callsWith("charge", idempotencyKey);
    }

    /** The refunds the platform sent with this key: more than one would be a double refund (BR-25). */
    public List<Call> refunds(String idempotencyKey) {
        return callsWith("refund", idempotencyKey);
    }

    /** The status queries the platform made for this key, instead of charging it again. */
    public List<Call> statuses(String idempotencyKey) {
        return callsWith("status", idempotencyKey);
    }

    private List<Call> callsWith(String operation, String idempotencyKey) {
        return calls.stream()
            .filter(call -> call.operation().equals(operation) && call.idempotencyKey().equals(idempotencyKey))
            .toList();
    }
}
