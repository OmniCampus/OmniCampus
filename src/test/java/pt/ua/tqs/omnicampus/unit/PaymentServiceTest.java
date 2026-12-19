package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.payments.api.FineResponse;
import pt.ua.tqs.omnicampus.payments.application.ChargeOutcome;
import pt.ua.tqs.omnicampus.payments.application.GatewayResult;
import pt.ua.tqs.omnicampus.payments.application.RegisteredCard;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts.ChargeStep;
import pt.ua.tqs.omnicampus.payments.application.PaymentCardRefusedException;
import pt.ua.tqs.omnicampus.payments.application.PaymentGateway;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayException;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayIdempotencyException;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayTimeoutException;
import pt.ua.tqs.omnicampus.payments.application.PaymentService;
import pt.ua.tqs.omnicampus.payments.domain.PaymentKind;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.FineCreated;
import pt.ua.tqs.omnicampus.payments.domain.FineStatus;
import pt.ua.tqs.omnicampus.payments.domain.PaymentGatewayUnavailableException;

/** Paying fines through the payment gateway (SCRUM-61, BR-25), around the attempts the ledger keeps. */
class PaymentServiceTest {

    private static final String KEY = PaymentAttempts.fineKey("f-1", 0);

    private static final Instant NOW = Instant.parse("2026-12-07T13:00:00Z");
    private static final String EMAIL = "ines.carvalho@uvs.example";
    private static final ChargeStep CHARGE = new ChargeStep("p-1", "tok_visa", new BigDecimal("1.50"), KEY,
        true);
    private static final ChargeStep RECONCILE = new ChargeStep("p-1", "tok_visa", new BigDecimal("1.50"), KEY,
        false);

    private final PaymentAttempts attempts = mock(PaymentAttempts.class);
    private final PaymentGateway gateway = mock(PaymentGateway.class);
    private final PaymentService service = new PaymentService(attempts, gateway);

    private Fine fine;

    @BeforeEach
    void setUp() {
        fine = Fine.overtime("f-1", "u-1", "r-1", 40, new BigDecimal("1.50"), NOW.minusSeconds(60));
        when(attempts.begin("f-1", EMAIL)).thenReturn(CHARGE);
    }

    @Test
    @DisplayName("An authorised charge pays the fine")
    void testAuthorised() {
        when(gateway.charge(null, "tok_visa", new BigDecimal("1.50"), KEY))
            .thenReturn(GatewayResult.of(ChargeOutcome.AUTHORISED));
        fine.markPaid();
        when(attempts.settle("p-1", ChargeOutcome.AUTHORISED)).thenReturn(fine);

        FineResponse paid = service.payFine(EMAIL, "f-1");

        assertThat(paid.status()).isEqualTo(FineStatus.PAID);
        assertThat(paid.amount()).isEqualByComparingTo("1.50");
    }

    @Test
    @DisplayName("A declined charge leaves the fine UNPAID and is answered with \"payment declined\"")
    void testDeclined() {
        when(gateway.charge(any(), anyString(), any(), anyString()))
            .thenReturn(GatewayResult.of(ChargeOutcome.DECLINED));
        when(attempts.settle("p-1", ChargeOutcome.DECLINED)).thenReturn(fine);

        assertThatThrownBy(() -> service.payFine(EMAIL, "f-1"))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("payment declined");
        assertThat(fine.getStatus()).isEqualTo(FineStatus.UNPAID);
    }

    @Test
    @DisplayName("When the gateway does not answer, the user is told to try again later")
    void testNoAnswer() {
        when(gateway.charge(any(), anyString(), any(), anyString())).thenThrow(new PaymentGatewayTimeoutException());
        when(attempts.settle("p-1", ChargeOutcome.PENDING)).thenReturn(fine);

        assertThatThrownBy(() -> service.payFine(EMAIL, "f-1"))
            .isInstanceOf(PaymentGatewayUnavailableException.class)
            .hasMessage("payment gateway did not answer, try again later");
        assertThat(fine.getStatus()).isEqualTo(FineStatus.UNPAID);
    }

    @Test
    @DisplayName("A gateway failure is recorded as a failed attempt, so the payment record is not lost")
    void testGatewayFailure() {
        when(gateway.charge(any(), anyString(), any(), anyString())).thenThrow(new PaymentGatewayException("gateway down"));
        when(attempts.settle("p-1", ChargeOutcome.FAILED)).thenReturn(fine);

        assertThatThrownBy(() -> service.payFine(EMAIL, "f-1"))
            .isInstanceOf(PaymentGatewayUnavailableException.class)
            .hasMessage("payment gateway unavailable, try again later");
        assertThat(fine.getStatus()).isEqualTo(FineStatus.UNPAID);
    }

    @Test
    @DisplayName("A stored attempt that got no answer is asked for its status, not charged again (BR-25)")
    void testReconcile() {
        when(attempts.begin("f-1", EMAIL)).thenReturn(RECONCILE);
        when(gateway.status(null, "tok_visa", new BigDecimal("1.50"), KEY, null))
            .thenReturn(GatewayResult.of(ChargeOutcome.AUTHORISED));
        fine.markPaid();
        when(attempts.settle("p-1", ChargeOutcome.AUTHORISED)).thenReturn(fine);

        FineResponse paid = service.payFine(EMAIL, "f-1");

        assertThat(paid.status()).isEqualTo(FineStatus.PAID);
        verify(gateway, never()).charge(any(), any(), any(), any());
    }

    @Test
    @DisplayName("An attempt with a stored gateway reference asks for that PaymentIntent, not a new create")
    void testReconcileByReference() {
        ChargeStep reconcile = new ChargeStep("p-1", "cus_1", "pm_1", null, "pi_1",
            new BigDecimal("1.50"), KEY, PaymentKind.CHARGE, false);
        when(attempts.begin("f-1", EMAIL)).thenReturn(reconcile);
        when(gateway.status("cus_1", "pm_1", new BigDecimal("1.50"), KEY, "pi_1"))
            .thenReturn(GatewayResult.of(ChargeOutcome.AUTHORISED));
        fine.markPaid();
        when(attempts.settle("p-1", ChargeOutcome.AUTHORISED)).thenReturn(fine);

        assertThat(service.payFine(EMAIL, "f-1").status()).isEqualTo(FineStatus.PAID);
        verify(gateway, never()).charge(any(), any(), any(), any());
    }

    @Test
    @DisplayName("An attempt the gateway never saw is sent again under the same key, never under a new one")
    void testReconcileUnknown() {
        when(attempts.begin("f-1", EMAIL)).thenReturn(RECONCILE);
        when(gateway.status(null, "tok_visa", new BigDecimal("1.50"), KEY, null))
            .thenReturn(GatewayResult.of(ChargeOutcome.PENDING));
        when(gateway.charge(null, "tok_visa", new BigDecimal("1.50"), KEY))
            .thenReturn(GatewayResult.of(ChargeOutcome.AUTHORISED));
        fine.markPaid();
        when(attempts.settle("p-1", ChargeOutcome.AUTHORISED)).thenReturn(fine);

        FineResponse paid = service.payFine(EMAIL, "f-1");

        assertThat(paid.status()).isEqualTo(FineStatus.PAID);
        verify(gateway).charge(null, "tok_visa", new BigDecimal("1.50"), KEY);
    }

    @Test
    @DisplayName("An idempotency conflict leaves the attempt open, never a failed charge that retries with a new key (BR-25)")
    void testIdempotencyConflict() {
        when(gateway.charge(any(), anyString(), any(), anyString()))
            .thenThrow(new PaymentGatewayIdempotencyException(new IllegalStateException("key reused")));
        when(attempts.settle("p-1", ChargeOutcome.PENDING)).thenReturn(fine);

        assertThatThrownBy(() -> service.payFine(EMAIL, "f-1"))
            .isInstanceOf(PaymentGatewayUnavailableException.class)
            .hasMessage("payment gateway did not answer, try again later");
        verify(attempts).settle("p-1", ChargeOutcome.PENDING);
    }

    @Test
    @DisplayName("A fine that is created is charged at once, without the caller waiting for a ride event")
    void testChargeOnCreation() {
        when(attempts.beginQuietly("f-1")).thenReturn(Optional.of(CHARGE));
        when(gateway.charge(any(), anyString(), any(), anyString()))
            .thenReturn(GatewayResult.of(ChargeOutcome.AUTHORISED));

        service.onFineCreated(new FineCreated("f-1"));

        verify(attempts).settle("p-1", ChargeOutcome.AUTHORISED);
    }

    @Test
    @DisplayName("A fine that needs no charge (paid, or without a card) is not sent to the gateway")
    void testNothingToCharge() {
        when(attempts.beginQuietly("f-1")).thenReturn(Optional.empty());

        service.onFineCreated(new FineCreated("f-1"));

        verifyNoInteractions(gateway);
    }

    @Test
    @DisplayName("A gateway problem while charging a new fine never escapes to the ride that created it")
    void testAutomaticChargeFails() {
        when(attempts.beginQuietly("f-1")).thenReturn(Optional.of(CHARGE));
        when(gateway.charge(any(), anyString(), any(), anyString())).thenThrow(new PaymentGatewayException("gateway down"));

        assertThatCode(() -> service.onFineCreated(new FineCreated("f-1"))).doesNotThrowAnyException();
        verify(attempts).settle("p-1", ChargeOutcome.FAILED);
    }

    @Test
    @DisplayName("The fines that were never sent to the gateway are charged by the sweeper")
    void testSweep() {
        when(attempts.outstandingFineIds()).thenReturn(List.of("f-1", "f-2"));
        when(attempts.beginQuietly(anyString())).thenReturn(Optional.empty());

        service.chargeOutstandingFines();

        verify(attempts, times(2)).beginQuietly(anyString());
    }

    @Test
    @DisplayName("Registering a card asks the gateway for the references and stores them in the ledger")
    void testRegisterCard() {
        when(attempts.userIdOf(EMAIL)).thenReturn("u-1");
        RegisteredCard card = new RegisteredCard("cus_1", "pm_1");
        when(gateway.registerCard("u-1", null, "pm_1")).thenReturn(card);

        service.registerCard(EMAIL, "pm_1");

        verify(attempts).saveCard("u-1", card);
    }

    @Test
    @DisplayName("A deposit is returned with a refund of its own key, never as a charge (BR-14, BR-25)")
    void testRefund() {
        ChargeStep refund = new ChargeStep("p-2", "tok_visa", new BigDecimal("50.00"), "refund-plan-p-1-0", true);
        when(gateway.refund(null, "tok_visa", new BigDecimal("50.00"), "refund-plan-p-1-0"))
            .thenReturn(GatewayResult.of(ChargeOutcome.AUTHORISED));

        assertThat(service.refund(refund)).isEqualTo(ChargeOutcome.AUTHORISED);
        verify(gateway, never()).charge(any(), any(), any(), any());
    }

    @Test
    @DisplayName("A refund reconciliation uses the stored refund reference when there is one (BR-25)")
    void testRefundReconcileByReference() {
        ChargeStep refund = new ChargeStep("p-2", "cus_1", "pm_1", "pi_1", "re_1",
            new BigDecimal("50.00"), "refund-plan-p-1-0", PaymentKind.REFUND, false);
        when(gateway.statusRefund("pi_1", "pm_1", new BigDecimal("50.00"), "refund-plan-p-1-0", "re_1"))
            .thenReturn(GatewayResult.of(ChargeOutcome.AUTHORISED));

        assertThat(service.refund(refund)).isEqualTo(ChargeOutcome.AUTHORISED);
        verify(gateway).statusRefund("pi_1", "pm_1", new BigDecimal("50.00"), "refund-plan-p-1-0", "re_1");
        verify(gateway, never()).refund(any(), any(), any(), any());
    }

    @Test
    @DisplayName("When the gateway does not answer, registering a card is told to try again later and saves nothing")
    void testRegisterCardNoAnswer() {
        when(gateway.registerCard(any(), any(), anyString())).thenThrow(new PaymentGatewayTimeoutException());

        assertThatThrownBy(() -> service.registerCard(EMAIL, "pm_1"))
            .isInstanceOf(PaymentGatewayUnavailableException.class)
            .hasMessage("payment gateway did not answer, try again later");
        verify(attempts, never()).saveCard(any(), any());
    }

    @Test
    @DisplayName("When the gateway fails, registering a card is not blamed on the card")
    void testRegisterCardGatewayFailure() {
        when(gateway.registerCard(any(), any(), anyString())).thenThrow(new PaymentGatewayException("gateway down"));

        assertThatThrownBy(() -> service.registerCard(EMAIL, "pm_1"))
            .isInstanceOf(PaymentGatewayUnavailableException.class)
            .hasMessage("payment gateway unavailable, try again later");
        verify(attempts, never()).saveCard(any(), any());
    }

    @Test
    @DisplayName("A card the gateway refuses is answered with the reason of the refusal")
    void testRegisterCardRefused() {
        when(gateway.registerCard(any(), any(), anyString())).thenThrow(new PaymentCardRefusedException("card declined"));

        assertThatThrownBy(() -> service.registerCard(EMAIL, "pm_1"))
            .isInstanceOf(PaymentCardRefusedException.class)
            .hasMessage("card declined");
        verify(attempts, never()).saveCard(any(), any());
    }
}
