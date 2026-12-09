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
import pt.ua.tqs.omnicampus.payments.domain.Payment;
import pt.ua.tqs.omnicampus.payments.domain.PaymentCard;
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
        Payment payment = new Payment("p-1", fine, KEY, NOW);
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
        when(fines.findOutstanding(FineStatus.UNPAID, PaymentStatus.DECLINED)).thenReturn(List.of(fine));

        assertThat(attempts.outstandingFineIds()).containsExactly("f-1");
    }

    @Test
    @DisplayName("Registering a card replaces the previous one, storing only the gateway token")
    void testRegisterCard() {
        attempts.registerCard(EMAIL, "tok_mastercard");

        ArgumentCaptor<PaymentCard> saved = ArgumentCaptor.forClass(PaymentCard.class);
        verify(cards).save(saved.capture());
        assertThat(saved.getValue().getUserId()).isEqualTo("u-1");
        assertThat(saved.getValue().getCardToken()).isEqualTo("tok_mastercard");
    }
}
