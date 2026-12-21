package pt.ua.tqs.omnicampus.integration;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import pt.ua.tqs.omnicampus.payments.application.GatewayResult;
import pt.ua.tqs.omnicampus.payments.application.PaymentGateway;
import pt.ua.tqs.omnicampus.payments.application.RegisteredCard;

/**
 * The payment port as the tests see it (SCRUM-61, BR-25): it records what the platform asked the gateway, so a
 * scenario can check the amount charged and that a retry asked for the status instead of charging again.
 */
public final class RecordingPaymentGateway implements PaymentGateway {

    /** One call the platform made to the gateway. */
    public record Call(String operation, String cardToken, BigDecimal amount, String idempotencyKey,
                       String chargeReference) {
    }

    private final PaymentGateway gateway;
    private final List<Call> calls = new CopyOnWriteArrayList<>();

    public RecordingPaymentGateway(PaymentGateway gateway) {
        this.gateway = gateway;
    }

    @Override
    public RegisteredCard registerCard(String userId, String customerId, String cardToken) {
        return gateway.registerCard(userId, customerId, cardToken);
    }

    @Override
    public GatewayResult charge(String customerId, String cardToken, BigDecimal amount, String idempotencyKey) {
        calls.add(new Call("charge", cardToken, amount, idempotencyKey, null));
        return gateway.charge(customerId, cardToken, amount, idempotencyKey);
    }

    @Override
    public GatewayResult status(String customerId, String cardToken, BigDecimal amount, String idempotencyKey,
                                String paymentReference) {
        calls.add(new Call("status", cardToken, amount, idempotencyKey, null));
        return gateway.status(customerId, cardToken, amount, idempotencyKey, paymentReference);
    }

    @Override
    public GatewayResult refund(String chargeReference, String cardToken, BigDecimal amount, String idempotencyKey) {
        calls.add(new Call("refund", cardToken, amount, idempotencyKey, chargeReference));
        return gateway.refund(chargeReference, cardToken, amount, idempotencyKey);
    }

    @Override
    public GatewayResult statusRefund(String chargeReference, String cardToken, BigDecimal amount,
                                      String idempotencyKey, String paymentReference) {
        calls.add(new Call("statusRefund", cardToken, amount, idempotencyKey, chargeReference));
        return gateway.statusRefund(chargeReference, cardToken, amount, idempotencyKey, paymentReference);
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
