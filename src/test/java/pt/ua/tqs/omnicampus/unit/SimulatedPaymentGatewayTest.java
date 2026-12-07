package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.payments.application.ChargeOutcome;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayTimeoutException;
import pt.ua.tqs.omnicampus.payments.infrastructure.SimulatedPaymentGateway;

/** The simulated payment gateway (SCRUM-61): test cards by token, and idempotent charges. */
class SimulatedPaymentGatewayTest {

    private static final BigDecimal AMOUNT = new BigDecimal("1.50");
    private final SimulatedPaymentGateway gateway = new SimulatedPaymentGateway();

    @Test
    @DisplayName("Any card authorises the charge, which is recorded once")
    void testAuthorised() {
        assertThat(gateway.charge("tok_visa", AMOUNT, "k-1")).isEqualTo(ChargeOutcome.AUTHORISED);

        assertThat(gateway.chargesWith("k-1")).singleElement()
            .satisfies(charge -> assertThat(charge.amount()).isEqualByComparingTo("1.50"));
    }

    @Test
    @DisplayName("The declining test card declines, and nothing is charged")
    void testDeclined() {
        assertThat(gateway.charge("tok_declined", AMOUNT, "k-1")).isEqualTo(ChargeOutcome.DECLINED);

        assertThat(gateway.chargesWith("k-1")).isEmpty();
    }

    @Test
    @DisplayName("A repeated key answers as the first time without charging again")
    void testIdempotent() {
        gateway.charge("tok_visa", AMOUNT, "k-1");

        assertThat(gateway.charge("tok_visa", AMOUNT, "k-1")).isEqualTo(ChargeOutcome.AUTHORISED);
        assertThat(gateway.chargesWith("k-1")).hasSize(1);
    }

    @Test
    @DisplayName("The timing-out test card charges but does not answer the first time; the retry is answered, not charged")
    void testTimeoutOnce() {
        assertThatThrownBy(() -> gateway.charge("tok_timeout_once", AMOUNT, "k-1"))
            .isInstanceOf(PaymentGatewayTimeoutException.class);
        assertThat(gateway.chargesWith("k-1")).hasSize(1);

        assertThat(gateway.charge("tok_timeout_once", AMOUNT, "k-1")).isEqualTo(ChargeOutcome.AUTHORISED);
        assertThat(gateway.chargesWith("k-1")).hasSize(1);
    }
}
