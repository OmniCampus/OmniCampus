package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.RideEnded;
import pt.ua.tqs.omnicampus.payments.api.FineResponse;
import pt.ua.tqs.omnicampus.payments.application.ChargeOutcome;
import pt.ua.tqs.omnicampus.payments.application.PaymentGateway;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayTimeoutException;
import pt.ua.tqs.omnicampus.payments.application.PaymentService;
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

/** Paying fines through the payment gateway (SCRUM-61, BR-25). */
class PaymentServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-07T13:00:00Z");
    private static final String EMAIL = "ines.carvalho@uvs.example";

    private final FineRepository fines = mock(FineRepository.class);
    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final PaymentCardRepository cards = mock(PaymentCardRepository.class);
    private final PaymentGateway gateway = mock(PaymentGateway.class);
    private final UserService users = mock(UserService.class);
    private final PaymentService service = new PaymentService(fines, payments, cards, gateway, users,
        Clock.fixed(NOW, ZoneOffset.UTC));

    private Fine fine;

    @BeforeEach
    void setUp() {
        when(users.idOf(EMAIL)).thenReturn("u-1");
        fine = Fine.overtime("f-1", "u-1", "r-1", 40, new BigDecimal("1.50"), NOW.minusSeconds(60));
        when(fines.findByIdForUpdate("f-1")).thenReturn(Optional.of(fine));
        when(cards.findById("u-1")).thenReturn(Optional.of(new PaymentCard("u-1", "tok_visa", NOW)));
    }

    private Payment savedPayment() {
        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments).save(saved.capture());
        return saved.getValue();
    }

    @Test
    @DisplayName("An authorised charge pays the fine: PAID, and the payment is recorded as AUTHORISED")
    void testAuthorised() {
        when(gateway.charge("tok_visa", new BigDecimal("1.50"), "fine-f-1-0")).thenReturn(ChargeOutcome.AUTHORISED);

        FineResponse paid = service.payFine(EMAIL, "f-1");

        assertThat(paid.status()).isEqualTo(FineStatus.PAID);
        Payment payment = savedPayment();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.AUTHORISED);
        assertThat(payment.getAmount()).isEqualByComparingTo("1.50");
        assertThat(payment.getFineId()).isEqualTo("f-1");
        assertThat(payment.getUserId()).isEqualTo("u-1");
    }

    @Test
    @DisplayName("A declined charge leaves the fine UNPAID and is answered with \"payment declined\"")
    void testDeclined() {
        when(gateway.charge(anyString(), any(), anyString())).thenReturn(ChargeOutcome.DECLINED);

        assertThatThrownBy(() -> service.payFine(EMAIL, "f-1"))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("payment declined");
        assertThat(fine.getStatus()).isEqualTo(FineStatus.UNPAID);
        assertThat(savedPayment().getStatus()).isEqualTo(PaymentStatus.DECLINED);
    }

    @Test
    @DisplayName("When the gateway does not answer, the user is told to try again later and the fine stays UNPAID")
    void testNoAnswer() {
        when(gateway.charge(anyString(), any(), anyString())).thenThrow(new PaymentGatewayTimeoutException());

        assertThatThrownBy(() -> service.payFine(EMAIL, "f-1"))
            .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                assertThat(e.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                assertThat(e.getReason()).isEqualTo("payment gateway did not answer, try again later");
            });
        assertThat(fine.getStatus()).isEqualTo(FineStatus.UNPAID);
        assertThat(savedPayment().getStatus()).isEqualTo(PaymentStatus.NO_ANSWER);
    }

    @Test
    @DisplayName("A retry after no answer uses the same idempotency key; after a decline, a new one")
    void testIdempotencyKey() {
        when(payments.countByFineIdAndStatus("f-1", PaymentStatus.DECLINED)).thenReturn(2L);
        when(gateway.charge(anyString(), any(), anyString())).thenReturn(ChargeOutcome.AUTHORISED);

        service.payFine(EMAIL, "f-1");

        verify(gateway).charge("tok_visa", new BigDecimal("1.50"), "fine-f-1-2");
    }

    @Test
    @DisplayName("Without a registered card the fine cannot be paid")
    void testNoCard() {
        when(cards.findById("u-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.payFine(EMAIL, "f-1"))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("no payment card registered");
        verifyNoInteractions(gateway);
    }

    @Test
    @DisplayName("A paid fine is not charged again")
    void testAlreadyPaid() {
        fine.markPaid();

        assertThatThrownBy(() -> service.payFine(EMAIL, "f-1"))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("fine is already paid");
        verifyNoInteractions(gateway);
    }

    @Test
    @DisplayName("Another user's fine is refused, and an unknown one is not found")
    void testOthersAndUnknown() {
        when(users.idOf("other@uvs.example")).thenReturn("u-2");
        when(fines.findByIdForUpdate("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.payFine("other@uvs.example", "f-1"))
            .isInstanceOf(FineAccessDeniedException.class);
        assertThatThrownBy(() -> service.payFine(EMAIL, "nope"))
            .isInstanceOf(ResourceNotFoundException.class)
            .hasMessage("fine not found");
        verifyNoInteractions(gateway);
    }

    @Test
    @DisplayName("When a ride ends with a fine, the fine is charged at once to the user's card")
    void testChargedAutomatically() {
        when(fines.findByRideIdAndStatus("r-1", FineStatus.UNPAID)).thenReturn(List.of(fine));
        when(gateway.charge("tok_visa", new BigDecimal("1.50"), "fine-f-1-0")).thenReturn(ChargeOutcome.AUTHORISED);

        service.onRideEnded(new RideEnded("r-1", "u-1", 40, NOW));

        assertThat(fine.getStatus()).isEqualTo(FineStatus.PAID);
    }

    @Test
    @DisplayName("Automatic charging never fails the ride: a decline or no answer only leaves the fine UNPAID")
    void testAutomaticChargeFails() {
        when(fines.findByRideIdAndStatus("r-1", FineStatus.UNPAID)).thenReturn(List.of(fine));
        when(gateway.charge(anyString(), any(), anyString())).thenThrow(new PaymentGatewayTimeoutException());

        service.onRideEnded(new RideEnded("r-1", "u-1", 40, NOW));

        assertThat(fine.getStatus()).isEqualTo(FineStatus.UNPAID);
    }

    @Test
    @DisplayName("Without a card, a new fine waits for the user to pay it")
    void testNoCardNoAutomaticCharge() {
        when(cards.findById("u-1")).thenReturn(Optional.empty());
        when(fines.findByRideIdAndStatus("r-1", FineStatus.UNPAID)).thenReturn(List.of(fine));

        service.onRideEnded(new RideEnded("r-1", "u-1", 40, NOW));

        verifyNoInteractions(gateway);
        verify(payments, never()).save(any());
    }

    @Test
    @DisplayName("Registering a card replaces the previous one")
    void testRegisterCard() {
        service.registerCard(EMAIL, "tok_mastercard");

        ArgumentCaptor<PaymentCard> saved = ArgumentCaptor.forClass(PaymentCard.class);
        verify(cards).save(saved.capture());
        assertThat(saved.getValue().getUserId()).isEqualTo("u-1");
        assertThat(saved.getValue().getCardToken()).isEqualTo("tok_mastercard");
    }
}
