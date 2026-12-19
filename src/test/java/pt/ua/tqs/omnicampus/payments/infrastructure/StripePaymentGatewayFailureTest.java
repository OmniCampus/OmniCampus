package pt.ua.tqs.omnicampus.payments.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.SocketTimeoutException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.stripe.exception.ApiConnectionException;
import com.stripe.exception.IdempotencyException;

import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayException;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayIdempotencyException;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayTimeoutException;

/** The Stripe adapter maps connection failures and timeouts to the port's exceptions (BR-25). */
class StripePaymentGatewayFailureTest {

    @Test
    @DisplayName("A socket timeout cause is mapped to PaymentGatewayTimeoutException")
    void testSocketTimeoutCause() {
        ApiConnectionException error = new ApiConnectionException("connection failed",
            new SocketTimeoutException("read timed out"));

        assertThat(StripePaymentGateway.failure(error)).isInstanceOf(PaymentGatewayTimeoutException.class);
        assertThat(StripePaymentGateway.isTimeout(error)).isTrue();
    }

    @Test
    @DisplayName("A timeout message without a cause is mapped to PaymentGatewayTimeoutException")
    void testTimeoutMessage() {
        ApiConnectionException error = new ApiConnectionException("request timed out");

        assertThat(StripePaymentGateway.failure(error)).isInstanceOf(PaymentGatewayTimeoutException.class);
    }

    @Test
    @DisplayName("A connection error that is not a timeout is a PaymentGatewayException")
    void testConnectionError() {
        ApiConnectionException error = new ApiConnectionException("connection reset", new IllegalStateException("x"));

        assertThat(StripePaymentGateway.failure(error)).isInstanceOf(PaymentGatewayException.class)
            .isNotInstanceOf(PaymentGatewayTimeoutException.class);
        assertThat(StripePaymentGateway.isTimeout(error)).isFalse();
    }

    @Test
    @DisplayName("A Stripe idempotency error maps to its explicit exception")
    void testIdempotencyError() {
        IdempotencyException error = new IdempotencyException("key reused with other parameters", "req_1",
            "idempotency_error", 400);

        assertThat(StripePaymentGateway.failure(error)).isInstanceOf(PaymentGatewayIdempotencyException.class)
            .isInstanceOf(PaymentGatewayException.class);
    }
}
