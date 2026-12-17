package pt.ua.tqs.omnicampus.payments.infrastructure;

import java.math.BigDecimal;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import pt.ua.tqs.omnicampus.payments.application.GatewayResult;
import pt.ua.tqs.omnicampus.payments.application.PaymentGateway;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayException;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayIdempotencyException;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayTimeoutException;
import pt.ua.tqs.omnicampus.payments.application.PaymentSettings;
import pt.ua.tqs.omnicampus.payments.application.RegisteredCard;

/**
 * The client of the payment gateway (SCRUM-61, BR-25): it applies the policy of the port, a deadline on every call
 * and a retry with the same idempotency key when the gateway failed before taking the charge. A call that got no
 * answer is not retried, because the charge may have been made; the caller reconciles it with
 * {@link PaymentGateway#status} instead.
 */
public class RetryingPaymentGateway implements PaymentGateway {

    private final PaymentGateway gateway;
    private final PaymentSettings settings;

    public RetryingPaymentGateway(PaymentGateway gateway, PaymentSettings settings) {
        this.gateway = gateway;
        this.settings = settings;
    }

    @Override
    public RegisteredCard registerCard(String userId, String customerId, String cardToken) {
        return withinDeadline(() -> gateway.registerCard(userId, customerId, cardToken));
    }

    @Override
    public GatewayResult charge(String customerId, String cardToken, BigDecimal amount, String idempotencyKey) {
        return call(() -> gateway.charge(customerId, cardToken, amount, idempotencyKey));
    }

    @Override
    public GatewayResult status(String customerId, String cardToken, BigDecimal amount, String idempotencyKey,
                                String paymentReference) {
        return call(() -> gateway.status(customerId, cardToken, amount, idempotencyKey, paymentReference));
    }

    @Override
    public GatewayResult refund(String chargeReference, String cardToken, BigDecimal amount, String idempotencyKey) {
        return call(() -> gateway.refund(chargeReference, cardToken, amount, idempotencyKey));
    }

    @Override
    public GatewayResult statusRefund(String chargeReference, String cardToken, BigDecimal amount,
                                      String idempotencyKey, String paymentReference) {
        return call(() -> gateway.statusRefund(chargeReference, cardToken, amount, idempotencyKey, paymentReference));
    }

    private <T> T call(Supplier<T> request) {
        for (int attempt = 1; ; attempt++) {
            try {
                return withinDeadline(request);
            } catch (PaymentGatewayTimeoutException e) {
                throw e;
            } catch (PaymentGatewayIdempotencyException e) {
                throw e;
            } catch (PaymentGatewayException e) {
                if (attempt >= settings.attempts()) {
                    throw e;
                }
            }
        }
    }

    private <T> T withinDeadline(Supplier<T> request) {
        try {
            return CompletableFuture.supplyAsync(request)
                .orTimeout(settings.timeout().toMillis(), TimeUnit.MILLISECONDS)
                .join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof PaymentGatewayException failure) {
                throw failure;
            }
            if (e.getCause() instanceof TimeoutException) {
                throw new PaymentGatewayTimeoutException();
            }
            throw new PaymentGatewayException("payment gateway call failed", e.getCause());
        }
    }
}
