package pt.ua.tqs.omnicampus.payments.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Selecting the payment adapter from configuration (BR-25). */
class PaymentsConfigTest {

    private final PaymentsConfig config = new PaymentsConfig();
    private final PaymentSettings payments = new PaymentSettings(Duration.ofSeconds(5), 2);

    @Test
    @DisplayName("The stripe provider builds the Stripe adapter with its keys")
    void testStripeProvider() {
        StripeSettings stripe = new StripeSettings("sk_test_123", "pk_test_123", "http://localhost");

        assertThat(config.paymentGateway(payments, stripe, "stripe")).isNotNull();
    }

    @Test
    @DisplayName("An unknown provider is refused at start-up")
    void testUnknownProvider() {
        StripeSettings stripe = new StripeSettings("sk_test_123", "pk_test_123", "http://localhost");

        assertThatThrownBy(() -> config.paymentGateway(payments, stripe, "other"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("unknown payment provider: other");
    }
}
