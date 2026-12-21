package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.payments.application.ChargeOutcome;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts.ChargeStep;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.FineAccessDeniedException;
import pt.ua.tqs.omnicampus.payments.domain.FineStatus;
import pt.ua.tqs.omnicampus.payments.domain.FineType;
import pt.ua.tqs.omnicampus.payments.domain.Payment;
import pt.ua.tqs.omnicampus.payments.domain.PaymentCard;
import pt.ua.tqs.omnicampus.payments.domain.PaymentKind;
import pt.ua.tqs.omnicampus.payments.domain.PaymentStatus;
import pt.ua.tqs.omnicampus.payments.infrastructure.FineRepository;
import pt.ua.tqs.omnicampus.payments.infrastructure.PaymentCardRepository;
import pt.ua.tqs.omnicampus.payments.infrastructure.PaymentRepository;
import pt.ua.tqs.omnicampus.service.UserService;

/** The attempts to charge a fine (SCRUM-61, BR-25): one key per charge, kept until the gateway settles it. */
class PaymentAttemptsTest {

    private static final String KEY = PaymentAttempts.fineKey("f-1", 0);

    private static final Instant NOW = Instant.parse("2026-12-07T13:00:00Z");
    private static final String EMAIL = "ines.carvalho@uvs.example";

    private final FineRepository fines = mock(FineRepository.class);
    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final PaymentCardRepository cards = mock(PaymentCardRepository.class);
    private final UserService users = mock(UserService.class);
    private final PaymentAttempts attempts = new PaymentAttempts(fines, payments, cards, users,
        Clock.fixed(NOW, ZoneOffset.UTC));

    private Fine fine;

    @BeforeEach
    void setUp() {
        when(users.idOf(EMAIL)).thenReturn("u-1");
        fine = Fine.overtime("f-1", "u-1", "r-1", 40, new BigDecimal("1.50"), NOW.minusSeconds(60));
        when(fines.findByIdForUpdate("f-1")).thenReturn(Optional.of(fine));
        when(cards.findById("u-1")).thenReturn(Optional.of(new PaymentCard("u-1", "tok_visa", NOW)));
        when(payments.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Payment attempt(PaymentStatus status) {
        Payment payment = new Payment("p-1", fine, "tok_visa", KEY, NOW);
        payment.settle(status);
        return payment;
    }

    @Test
    @DisplayName("The first attempt is stored with a new key before the gateway is called")
    void testFirstAttempt() {
        ChargeStep step = attempts.begin("f-1", EMAIL);

        assertThat(step.send()).isTrue();
        assertThat(step.idempotencyKey()).isEqualTo(KEY);
        assertThat(step.cardToken()).isEqualTo("tok_visa");
        assertThat(step.amount()).isEqualByComparingTo("1.50");
        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(saved.getValue().getIdempotencyKey()).isEqualTo(KEY);
        assertThat(saved.getValue().getPaymentMethod()).isEqualTo("tok_visa");
    }

    @Test
    @DisplayName("An attempt that got no answer is asked for its status under the same key, never charged again")
    void testReconcileNoAnswer() {
        when(payments.findFirstByFineIdOrderByCreatedAtDesc("f-1"))
            .thenReturn(Optional.of(attempt(PaymentStatus.NO_ANSWER)));

        ChargeStep step = attempts.begin("f-1", EMAIL);

        assertThat(step.send()).isFalse();
        assertThat(step.idempotencyKey()).isEqualTo(KEY);
        verify(payments, never()).save(any(Payment.class));
    }

    @Test
    @DisplayName("An open attempt reconciles with the payment method and reference it was sent with, not the current card")
    void testOpenAttemptUsesStoredPaymentMethod() {
        Payment open = new Payment("p-1", fine, "pm_old", KEY, NOW);
        open.settle(PaymentStatus.NO_ANSWER);
        open.recordReference("pi_1");
        when(payments.findFirstByFineIdOrderByCreatedAtDesc("f-1")).thenReturn(Optional.of(open));

        ChargeStep step = attempts.begin("f-1", EMAIL);

        assertThat(step.send()).isFalse();
        assertThat(step.cardToken()).isEqualTo("pm_old");
        assertThat(step.gatewayReference()).isEqualTo("pi_1");
        assertThat(step.idempotencyKey()).isEqualTo(KEY);
    }

    @Test
    @DisplayName("After a decline the next attempt is a new charge with a new key")
    void testNewKeyAfterDecline() {
        when(payments.findFirstByFineIdOrderByCreatedAtDesc("f-1"))
            .thenReturn(Optional.of(attempt(PaymentStatus.DECLINED)));
        when(payments.countByFineId("f-1")).thenReturn(1L);

        ChargeStep step = attempts.begin("f-1", EMAIL);

        assertThat(step.send()).isTrue();
        assertThat(step.idempotencyKey()).isEqualTo("fine-f-1-1");
    }

    @Test
    @DisplayName("A fine that is already paid is not charged again")
    void testAlreadyPaid() {
        fine.markPaid();

        assertThatThrownBy(() -> attempts.begin("f-1", EMAIL))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("fine is already paid");
        verify(payments, never()).save(any(Payment.class));
    }

    @Test
    @DisplayName("Another user's fine is refused, and an unknown one is not found")
    void testOthersAndUnknown() {
        when(users.idOf("other@uvs.example")).thenReturn("u-2");
        when(fines.findByIdForUpdate("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> attempts.begin("f-1", "other@uvs.example"))
            .isInstanceOf(FineAccessDeniedException.class);
        assertThatThrownBy(() -> attempts.begin("nope", EMAIL))
            .isInstanceOf(ResourceNotFoundException.class)
            .hasMessage("fine not found");
        verify(payments, never()).save(any(Payment.class));
    }

    @Test
    @DisplayName("Without a registered card the fine cannot be charged")
    void testNoCard() {
        when(cards.findById("u-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> attempts.begin("f-1", EMAIL))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("no payment card registered");
        verify(payments, never()).save(any(Payment.class));
    }

    @Test
    @DisplayName("An authorised answer is recorded and pays the fine")
    void testSettleAuthorised() {
        Payment payment = attempt(PaymentStatus.PENDING);
        when(payments.findById("p-1")).thenReturn(Optional.of(payment));

        Fine settled = attempts.settle("p-1", ChargeOutcome.AUTHORISED);

        assertThat(settled.getStatus()).isEqualTo(FineStatus.PAID);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.AUTHORISED);
    }

    @Test
    @DisplayName("A decline and a failure leave the fine UNPAID, and the attempt is kept")
    void testSettleUnpaid() {
        Payment declined = attempt(PaymentStatus.PENDING);
        when(payments.findById("p-1")).thenReturn(Optional.of(declined));
        attempts.settle("p-1", ChargeOutcome.DECLINED);
        assertThat(declined.getStatus()).isEqualTo(PaymentStatus.DECLINED);
        assertThat(fine.getStatus()).isEqualTo(FineStatus.UNPAID);

        Payment failed = attempt(PaymentStatus.PENDING);
        when(payments.findById("p-2")).thenReturn(Optional.of(failed));
        attempts.settle("p-2", ChargeOutcome.FAILED);
        assertThat(failed.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(fine.getStatus()).isEqualTo(FineStatus.UNPAID);
    }

    @Test
    @DisplayName("No answer keeps the attempt open, so the next payment asks the gateway instead of charging")
    void testSettleNoAnswer() {
        Payment payment = attempt(PaymentStatus.PENDING);
        when(payments.findById("p-1")).thenReturn(Optional.of(payment));

        attempts.settle("p-1", ChargeOutcome.PENDING);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.NO_ANSWER);
        assertThat(payment.isOpen()).isTrue();
        assertThat(fine.getStatus()).isEqualTo(FineStatus.UNPAID);
    }

    @Test
    @DisplayName("The outstanding fines are the unpaid ones whose latest charge was not declined")
    void testOutstanding() {
        when(fines.findOutstanding(FineStatus.UNPAID, PaymentStatus.DECLINED, FineType.LATE_RETURN))
            .thenReturn(List.of(fine));

        assertThat(attempts.outstandingFineIds()).containsExactly("f-1");
    }

    @Test
    @DisplayName("A late-return fine is never charged to the card: it comes out of the deposit (BR-20)")
    void testLateReturnIsNotCharged() {
        Fine late = Fine.lateReturn("f-2", "u-1", "plan-1", 1, new BigDecimal("2.00"), NOW);
        when(fines.findByIdForUpdate("f-2")).thenReturn(Optional.of(late));

        assertThatThrownBy(() -> attempts.begin("f-2", EMAIL))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage(Fine.LATE_RETURN_FROM_DEPOSIT);
    }

    @Test
    @DisplayName("Registering a card replaces the previous one, storing only the gateway references")
    void testRegisterCard() {
        attempts.saveCard("u-1", new pt.ua.tqs.omnicampus.payments.application.RegisteredCard("cus_1", "pm_1"));

        ArgumentCaptor<PaymentCard> saved = ArgumentCaptor.forClass(PaymentCard.class);
        verify(cards).save(saved.capture());
        assertThat(saved.getValue().getUserId()).isEqualTo("u-1");
        assertThat(saved.getValue().getCardToken()).isEqualTo("pm_1");
        assertThat(saved.getValue().getCustomerId()).isEqualTo("cus_1");
    }

    private static Payment planAttempt(String planId, String key, PaymentKind kind, BigDecimal amount) {
        return Payment.forPlan("pay-1", "u-1", planId, amount, kind, "tok_visa", key, NOW);
    }

    @Test
    @DisplayName("The first attempt to charge a plan holds its price and deposit under one key (BR-14)")
    void testFirstPlanCharge() {
        when(payments.countByPlanIdAndKind("p-1", PaymentKind.CHARGE)).thenReturn(0L);

        ChargeStep step = attempts.beginPlanCharge("p-1", "u-1", new BigDecimal("110.00"));

        assertThat(step.send()).isTrue();
        assertThat(step.idempotencyKey()).isEqualTo("plan-p-1-0");
        assertThat(step.amount()).isEqualByComparingTo("110.00");
        assertThat(step.cardToken()).isEqualTo("tok_visa");
        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments).save(saved.capture());
        assertThat(saved.getValue().getPlanId()).isEqualTo("p-1");
        assertThat(saved.getValue().getKind()).isEqualTo(PaymentKind.CHARGE);
        assertThat(saved.getValue().getStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    @DisplayName("A plan charge that got no answer is asked for its status with its own card and reference (BR-25)")
    void testPlanReconcile() {
        Payment payment = Payment.forPlan("pay-1", "u-1", "p-1", new BigDecimal("110.00"), PaymentKind.CHARGE,
            "pm_old", "plan-p-1-0", NOW);
        payment.settle(PaymentStatus.NO_ANSWER);
        payment.recordReference("pi_1");
        when(payments.findFirstByPlanIdAndKindOrderByCreatedAtDesc("p-1", PaymentKind.CHARGE))
            .thenReturn(Optional.of(payment));

        ChargeStep step = attempts.beginPlanCharge("p-1", "u-1", new BigDecimal("110.00"));

        assertThat(step.send()).isFalse();
        assertThat(step.idempotencyKey()).isEqualTo("plan-p-1-0");
        assertThat(step.cardToken()).isEqualTo("pm_old");
        assertThat(step.gatewayReference()).isEqualTo("pi_1");
        verify(payments, never()).save(any(Payment.class));
    }

    @Test
    @DisplayName("After a decline, a new charge of the plan gets a new key")
    void testPlanNewKeyAfterDecline() {
        Payment payment = planAttempt("p-1", "plan-p-1-0", PaymentKind.CHARGE, new BigDecimal("110.00"));
        payment.settle(PaymentStatus.DECLINED);
        when(payments.findFirstByPlanIdAndKindOrderByCreatedAtDesc("p-1", PaymentKind.CHARGE))
            .thenReturn(Optional.of(payment));
        when(payments.countByPlanIdAndKind("p-1", PaymentKind.CHARGE)).thenReturn(1L);

        assertThat(attempts.beginPlanCharge("p-1", "u-1", new BigDecimal("110.00")).idempotencyKey())
            .isEqualTo("plan-p-1-1");
    }

    @Test
    @DisplayName("The refund of a deposit is an attempt of its own, with its own key (BR-14, BR-25)")
    void testPlanRefund() {
        when(payments.countByPlanIdAndKind("p-1", PaymentKind.REFUND)).thenReturn(0L);

        ChargeStep step = attempts.beginPlanRefund("p-1", "u-1", new BigDecimal("50.00"));

        assertThat(step.send()).isTrue();
        assertThat(step.idempotencyKey()).isEqualTo("refund-plan-p-1-0");
        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments).save(saved.capture());
        assertThat(saved.getValue().getKind()).isEqualTo(PaymentKind.REFUND);
        assertThat(saved.getValue().getAmount()).isEqualByComparingTo("50.00");
        assertThat(saved.getValue().getPaymentMethod()).isEqualTo("tok_visa");
    }

    @Test
    @DisplayName("Each renewal of a plan is an attempt of its own kind, numbered after the earlier ones (SCRUM-53, BR-25)")
    void testPlanRenewal() {
        when(payments.countByPlanIdAndKind("p-1", PaymentKind.RENEWAL)).thenReturn(1L);

        ChargeStep step = attempts.beginPlanRenewal("p-1", "u-1", new BigDecimal("15.00"));

        assertThat(step.send()).isTrue();
        assertThat(step.idempotencyKey()).isEqualTo("renewal-plan-p-1-1");
        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments).save(saved.capture());
        assertThat(saved.getValue().getKind()).isEqualTo(PaymentKind.RENEWAL);
        assertThat(saved.getValue().getAmount()).isEqualByComparingTo("15.00");
    }

    @Test
    @DisplayName("The gateway's answer to a plan payment is recorded without touching a fine")
    void testSettlePlan() {
        Payment payment = planAttempt("p-1", "plan-p-1-0", PaymentKind.CHARGE, new BigDecimal("110.00"));
        when(payments.findById("pay-1")).thenReturn(Optional.of(payment));

        assertThat(attempts.settlePlan("pay-1", ChargeOutcome.AUTHORISED).getStatus())
            .isEqualTo(PaymentStatus.AUTHORISED);
        verify(fines, never()).findByIdForUpdate(any());
    }

    @Test
    @DisplayName("Only a user with a registered card can be charged for a plan (BR-14)")
    void testHasCard() {
        when(cards.existsById("u-1")).thenReturn(true);

        assertThat(attempts.hasCard("u-1")).isTrue();
        assertThat(attempts.hasCard("u-2")).isFalse();
    }

    @Test
    @DisplayName("A payment keeps its gateway reference and ignores a missing one")
    void testGatewayReference() {
        Payment payment = new Payment("p-1", fine, "tok_visa", KEY, NOW);

        payment.recordReference("pi_1");
        assertThat(payment.getGatewayReference()).isEqualTo("pi_1");

        payment.recordReference(null);
        assertThat(payment.getGatewayReference()).isEqualTo("pi_1");
    }

    @Test
    @DisplayName("Recording a reference ignores a null reference and saves a present one")
    void testRecordReference() {
        Payment payment = new Payment("p-1", fine, "tok_visa", KEY, NOW);
        when(payments.findById("p-1")).thenReturn(Optional.of(payment));

        attempts.recordReference("p-1", null);
        verify(payments, never()).save(payment);

        attempts.recordReference("p-1", "pi_1");
        assertThat(payment.getGatewayReference()).isEqualTo("pi_1");
        verify(payments).save(payment);
    }

    @Test
    @DisplayName("A fine already paid or absent has nothing to charge automatically")
    void testQuietlyEmpty() {
        fine.markPaid();
        when(fines.findByIdForUpdate("f-1")).thenReturn(Optional.of(fine));
        when(fines.findByIdForUpdate("missing")).thenReturn(Optional.empty());

        assertThat(attempts.beginQuietly("f-1")).isEmpty();
        assertThat(attempts.beginQuietly("missing")).isEmpty();
    }

    @Test
    @DisplayName("A fine refund reuses an open attempt and carries its charge's gateway reference")
    void testOpenFineRefund() {
        Payment charge = attempt(PaymentStatus.AUTHORISED);
        charge.recordReference("pi_1");
        Payment refund = Payment.refundOf("r-1", fine, "pm_old", "refund-fine-f-1-0", NOW);
        refund.settle(PaymentStatus.NO_ANSWER);
        refund.recordReference("re_1");
        when(payments.findFirstByFineIdAndKindAndStatusOrderByCreatedAtDesc("f-1", PaymentKind.CHARGE,
            PaymentStatus.AUTHORISED)).thenReturn(Optional.of(charge));
        when(payments.findFirstByFineIdAndKindOrderByCreatedAtDesc("f-1", PaymentKind.REFUND))
            .thenReturn(Optional.of(refund));

        ChargeStep step = attempts.beginFineRefund(fine);

        assertThat(step.send()).isFalse();
        assertThat(step.chargeReference()).isEqualTo("pi_1");
        assertThat(step.cardToken()).isEqualTo("pm_old");
        assertThat(step.gatewayReference()).isEqualTo("re_1");
        assertThat(step.idempotencyKey()).isEqualTo("refund-fine-f-1-0");
    }

    @Test
    @DisplayName("A deposit damage fine refunds from the plan's charge, which took the deposit (BR-22, BR-24)")
    void testDepositFineRefundUsesPlanCharge() {
        Fine depositFine = Fine.damage("f-d", "u-1", null, "p-1", "FRAME", new BigDecimal("50.00"), true, NOW);
        Payment planCharge = Payment.forPlan("p-plan", "u-1", "p-1", new BigDecimal("65.00"), PaymentKind.CHARGE,
            "tok_visa", "plan-p-1-0", NOW);
        planCharge.settle(PaymentStatus.AUTHORISED);
        planCharge.recordReference("pi_plan");
        when(payments.findFirstByFineIdAndKindAndStatusOrderByCreatedAtDesc("f-d", PaymentKind.CHARGE,
            PaymentStatus.AUTHORISED)).thenReturn(Optional.empty());
        when(payments.findFirstByPlanIdAndKindAndStatusOrderByCreatedAtDesc("p-1", PaymentKind.CHARGE,
            PaymentStatus.AUTHORISED)).thenReturn(Optional.of(planCharge));
        when(payments.findFirstByFineIdAndKindOrderByCreatedAtDesc("f-d", PaymentKind.REFUND))
            .thenReturn(Optional.empty());

        ChargeStep step = attempts.beginFineRefund(depositFine);

        assertThat(step.send()).isTrue();
        assertThat(step.chargeReference()).isEqualTo("pi_plan");
        assertThat(step.amount()).isEqualByComparingTo("50.00");
        assertThat(step.idempotencyKey()).isEqualTo(PaymentAttempts.fineRefundKey("f-d", 0));
        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments).save(saved.capture());
        assertThat(saved.getValue().getFineId()).isEqualTo("f-d");
        assertThat(saved.getValue().getKind()).isEqualTo(PaymentKind.REFUND);
    }
}
