package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Queue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.payments.application.ChargeOutcome;
import pt.ua.tqs.omnicampus.payments.application.GatewayResult;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayException;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayTimeoutException;
import pt.ua.tqs.omnicampus.payments.application.PaymentSettings;
import pt.ua.tqs.omnicampus.payments.application.RegisteredCard;
import pt.ua.tqs.omnicampus.payments.infrastructure.RetryingPaymentGateway;
import pt.ua.tqs.omnicampus.payments.infrastructure.SimulatedPaymentGateway;

/** The timeout and retry policy of the payment port (SCRUM-61, BR-25). */
class RetryingPaymentGatewayTest {

    private static final BigDecimal AMOUNT = new BigDecimal("1.50");
    private static final PaymentSettings SETTINGS = new PaymentSettings(Duration.ofSeconds(5), 2);

    /** The sandbox, with the answers a test chooses; it counts the calls to see the retries. */
    private static final class StubGateway extends SimulatedPaymentGateway {

        private final Queue<RuntimeException> failures = new ArrayDeque<>();
        private long delayMillis;
        private int calls;

        @Override
        public GatewayResult charge(String customerId, String cardToken, BigDecimal amount, String idempotencyKey) {
            calls++;
            RuntimeException failure = failures.poll();
            if (failure != null) {
                throw failure;
            }
            pause();
            return GatewayResult.of(ChargeOutcome.AUTHORISED);
        }

        @Override
        public RegisteredCard registerCard(String userId, String customerId, String cardToken) {
            pause();
            return super.registerCard(userId, customerId, cardToken);
        }

        private void pause() {
            if (delayMillis > 0) {
                try {
                    Thread.sleep(delayMillis);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    @Test
    @DisplayName("A failure that did not take the charge is retried with the same key")
    void testRetried() {
        StubGateway gateway = new StubGateway();
        gateway.failures.add(new PaymentGatewayException("connection reset"));

        GatewayResult outcome = new RetryingPaymentGateway(gateway, SETTINGS).charge(null, "tok_visa", AMOUNT, "k-1");

        assertThat(outcome.outcome()).isEqualTo(ChargeOutcome.AUTHORISED);
        assertThat(gateway.calls).isEqualTo(2);
    }

    @Test
    @DisplayName("A timeout is not retried, because the charge may have been made")
    void testTimeoutNotRetried() {
        StubGateway gateway = new StubGateway();
        gateway.failures.add(new PaymentGatewayTimeoutException());

        assertThatThrownBy(() -> new RetryingPaymentGateway(gateway, SETTINGS).charge(null, "tok_visa", AMOUNT, "k-1"))
            .isInstanceOf(PaymentGatewayTimeoutException.class);
        assertThat(gateway.calls).isEqualTo(1);
    }

    @Test
    @DisplayName("A failure that persists is thrown after the attempts of the policy")
    void testPersistentFailure() {
        StubGateway gateway = new StubGateway();
        gateway.failures.add(new PaymentGatewayException("connection reset"));
        gateway.failures.add(new PaymentGatewayException("connection reset"));

        assertThatThrownBy(() -> new RetryingPaymentGateway(gateway, SETTINGS).charge(null, "tok_visa", AMOUNT, "k-1"))
            .isInstanceOf(PaymentGatewayException.class);
        assertThat(gateway.calls).isEqualTo(2);
    }

    @Test
    @DisplayName("A call that takes longer than the timeout gets no answer")
    void testDeadline() {
        StubGateway gateway = new StubGateway();
        gateway.delayMillis = 200;

        assertThatThrownBy(() -> new RetryingPaymentGateway(gateway, new PaymentSettings(Duration.ofMillis(10), 1))
            .charge(null, "tok_visa", AMOUNT, "k-1"))
            .isInstanceOf(PaymentGatewayTimeoutException.class);
    }

    @Test
    @DisplayName("Registering a card also gets the deadline of the gateway call")
    void testRegisterDeadline() {
        StubGateway gateway = new StubGateway();
        gateway.delayMillis = 200;

        assertThatThrownBy(() -> new RetryingPaymentGateway(gateway, new PaymentSettings(Duration.ofMillis(10), 1))
            .registerCard("u-1", null, "pm_1"))
            .isInstanceOf(PaymentGatewayTimeoutException.class);
    }
}
