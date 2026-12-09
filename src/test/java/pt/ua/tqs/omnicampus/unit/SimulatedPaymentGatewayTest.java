package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.payments.application.ChargeOutcome;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayException;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayTimeoutException;
import pt.ua.tqs.omnicampus.payments.infrastructure.SimulatedPaymentGateway;

/** The simulated payment gateway (SCRUM-61): test cards by token, idempotent charges and the status of a charge. */
class SimulatedPaymentGatewayTest {

    private static final BigDecimal AMOUNT = new BigDecimal("1.50");
    private final SimulatedPaymentGateway gateway = new SimulatedPaymentGateway();

    @Test
    @DisplayName("Any card authorises the charge, and the status of its key is authorised")
    void testAuthorised() {
        assertThat(gateway.charge("tok_visa", AMOUNT, "k-1")).isEqualTo(ChargeOutcome.AUTHORISED);
        assertThat(gateway.status("k-1")).isEqualTo(ChargeOutcome.AUTHORISED);
    }

    @Test
    @DisplayName("The declining test card declines, and its status is declined")
    void testDeclined() {
        assertThat(gateway.charge("tok_declined", AMOUNT, "k-1")).isEqualTo(ChargeOutcome.DECLINED);
        assertThat(gateway.status("k-1")).isEqualTo(ChargeOutcome.DECLINED);
    }

    @Test
    @DisplayName("A repeated key answers as the first time")
    void testIdempotent() {
        gateway.charge("tok_visa", AMOUNT, "k-1");

        assertThat(gateway.charge("tok_visa", AMOUNT, "k-1")).isEqualTo(ChargeOutcome.AUTHORISED);
    }

    @Test
    @DisplayName("The timing-out test card charges but does not answer; the status of the key shows the charge")
    void testTimeoutOnce() {
        assertThatThrownBy(() -> gateway.charge("tok_timeout_once", AMOUNT, "k-1"))
            .isInstanceOf(PaymentGatewayTimeoutException.class);

        assertThat(gateway.status("k-1")).isEqualTo(ChargeOutcome.AUTHORISED);
    }

    @Test
    @DisplayName("A key the gateway never settled has no answer yet")
    void testUnknown() {
        assertThat(gateway.status("k-unknown")).isEqualTo(ChargeOutcome.PENDING);
    }

    @Test
    @DisplayName("The unavailable test card fails before taking the charge")
    void testUnavailable() {
        assertThatThrownBy(() -> gateway.charge("tok_unavailable", AMOUNT, "k-1"))
            .isInstanceOf(PaymentGatewayException.class)
            .isNotInstanceOf(PaymentGatewayTimeoutException.class);
        assertThat(gateway.status("k-1")).isEqualTo(ChargeOutcome.PENDING);
    }
}
