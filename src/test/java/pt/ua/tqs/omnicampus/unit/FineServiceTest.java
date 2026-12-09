package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.SimpleTransactionStatus;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.NoShowRecorded;
import pt.ua.tqs.omnicampus.domain.RideEnded;
import pt.ua.tqs.omnicampus.payments.api.FineResponse;
import pt.ua.tqs.omnicampus.payments.api.NoShowStanding;
import pt.ua.tqs.omnicampus.payments.application.FineService;
import pt.ua.tqs.omnicampus.payments.application.NoShowHistory;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.FineCreated;
import pt.ua.tqs.omnicampus.payments.domain.FineStatus;
import pt.ua.tqs.omnicampus.payments.domain.FineType;
import pt.ua.tqs.omnicampus.payments.domain.OvertimeFine;
import pt.ua.tqs.omnicampus.payments.infrastructure.FineRepository;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;
import pt.ua.tqs.omnicampus.service.UserService;

class FineServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T16:00:00Z");

    private final FineRepository fines = mock(FineRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final NoShowHistory noShows = mock(NoShowHistory.class);
    private final UserService users = mock(UserService.class);
    private final PolicyService policy = mock(PolicyService.class);
    private final FineService service = new FineService(fines, policy, users, events, noShows,
        Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void setUp() {
        when(fines.save(any(Fine.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(policy.overtimeFineAmount(ArgumentMatchers.anyLong())).thenAnswer(invocation ->
            OvertimeFine.amount(invocation.getArgument(0), new BigDecimal("0.50"), Duration.ofMinutes(15),
                new BigDecimal("10.00")));
        when(policy.noShowFine(3)).thenReturn(new BigDecimal("2.00"));
        when(policy.noShowFine(2)).thenReturn(BigDecimal.ZERO);
        when(policy.noShowWarning(2)).thenReturn(true);
        when(policy.noShowWarning(1)).thenReturn(false);
    }

    @Test
    @DisplayName("A ride ended with 30 minutes of overtime gets an unpaid overtime fine of 1.00 EUR (BR-19)")
    void testOvertimeFine() {
        service.onRideEnded(new RideEnded("ride-1", "u-1", 30, NOW));

        ArgumentCaptor<Fine> saved = ArgumentCaptor.forClass(Fine.class);
        verify(fines).save(saved.capture());
        Fine fine = saved.getValue();
        assertThat(fine.getType()).isEqualTo(FineType.OVERTIME);
        assertThat(fine.getAmount()).isEqualTo(new BigDecimal("1.00"));
        assertThat(fine.getStatus()).isEqualTo(FineStatus.UNPAID);
        assertThat(fine.getUserId()).isEqualTo("u-1");
        assertThat(fine.getRideId()).isEqualTo("ride-1");
        assertThat(fine.getReason()).isEqualTo("overtime of 30 minutes");
        assertThat(fine.getCreatedAt()).isEqualTo(NOW);
        assertThat(fine.getId()).isNotBlank();
    }

    @Test
    @DisplayName("The fine is published as created, so the payments service charges it (SCRUM-61)")
    void testFineCreatedPublished() {
        service.onRideEnded(new RideEnded("ride-1", "u-1", 30, NOW));

        ArgumentCaptor<Fine> saved = ArgumentCaptor.forClass(Fine.class);
        verify(fines).save(saved.capture());
        verify(events).publishEvent(new FineCreated(saved.getValue().getId()));
    }

    @Test
    @DisplayName("A ride ended in time is not fined")
    void testNoOvertimeNoFine() {
        service.onRideEnded(new RideEnded("ride-1", "u-1", 0, NOW));

        verify(fines, never()).save(any());
        verifyNoInteractions(events);
    }

    @Test
    @DisplayName("A fine always has a positive amount")
    void testPositiveAmount() {
        assertThatThrownBy(() -> Fine.overtime("f", "u", "r", 0, BigDecimal.ZERO, NOW))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Fine.noShow("f", "u", "res", 3, BigDecimal.ZERO, NOW))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("The third no-show within the window is fined 2.00 EUR and names the reservation (BR-21)")
    void testThirdNoShowIsFined() {
        service.onNoShowRecorded(new NoShowRecorded("res-3", "u-1", 3));

        ArgumentCaptor<Fine> saved = ArgumentCaptor.forClass(Fine.class);
        verify(fines).save(saved.capture());
        Fine fine = saved.getValue();
        assertThat(fine.getType()).isEqualTo(FineType.NO_SHOW);
        assertThat(fine.getAmount()).isEqualTo(new BigDecimal("2.00"));
        assertThat(fine.getStatus()).isEqualTo(FineStatus.UNPAID);
        assertThat(fine.getUserId()).isEqualTo("u-1");
        assertThat(fine.getReservationId()).isEqualTo("res-3");
        assertThat(fine.getReason()).isEqualTo("3 no-shows in the window");
        assertThat(fine.getCreatedAt()).isEqualTo(NOW);
        assertThat(fine.getId()).isNotBlank();
    }

    @Test
    @DisplayName("The second no-show in the window is not fined (BR-21)")
    void testSecondNoShowNotFined() {
        service.onNoShowRecorded(new NoShowRecorded("res-2", "u-1", 2));

        verify(fines, never()).save(any());
    }

    @Test
    @DisplayName("The user is warned from the second no-show in the window on (BR-21)")
    void testNoShowStanding() {
        when(users.idOf("ines@uvs.example")).thenReturn("u-1");
        when(noShows.countInWindow("u-1")).thenReturn(2L);

        NoShowStanding standing = service.noShowStanding("ines@uvs.example");

        assertThat(standing.noShowsInWindow()).isEqualTo(2);
        assertThat(standing.warned()).isTrue();
    }

    @Test
    @DisplayName("A single no-show in the window does not warn the user yet (BR-21)")
    void testNoShowStandingNotWarned() {
        when(users.idOf("ines@uvs.example")).thenReturn("u-1");
        when(noShows.countInWindow("u-1")).thenReturn(1L);

        NoShowStanding standing = service.noShowStanding("ines@uvs.example");

        assertThat(standing.noShowsInWindow()).isEqualTo(1);
        assertThat(standing.warned()).isFalse();
    }

    @Test
    @DisplayName("A late-return fine already paid is never repriced by the daily job (BR-20)")
    void testPaidLateReturnNotRepriced() {
        Fine paid = mock(Fine.class);
        when(paid.getStatus()).thenReturn(FineStatus.PAID);
        when(fines.findByPlanIdAndType("p-1", FineType.LATE_RETURN)).thenReturn(Optional.of(paid));

        service.recordLateReturn("p-1", "u-1", 5, new BigDecimal("10.00"));

        verify(paid, never()).repriceLateReturn(anyLong(), any());
        verify(fines, never()).save(any());
    }

    @Test
    @DisplayName("A user lists their own fines")
    void testListOwn() {
        when(users.idOf("ines@uvs.example")).thenReturn("u-1");
        when(fines.findByUserIdOrderByCreatedAtDesc("u-1"))
            .thenReturn(List.of(Fine.overtime("f-1", "u-1", "ride-1", 16, new BigDecimal("1.00"), NOW)));

        List<FineResponse> own = service.listOwn("ines@uvs.example");

        assertThat(own).singleElement().satisfies(f -> {
            assertThat(f.id()).isEqualTo("f-1");
            assertThat(f.amount()).isEqualTo(new BigDecimal("1.00"));
            assertThat(f.status()).isEqualTo(FineStatus.UNPAID);
        });
    }

    @Test
    @DisplayName("An operation of a user with an unpaid fine is refused with \"unpaid fines\" (BR-23)")
    void testRequireNoUnpaidFines() {
        when(fines.existsByUserIdAndStatus("u-1", FineStatus.UNPAID)).thenReturn(true);

        assertThatThrownBy(() -> service.requireNoUnpaidFines("u-1"))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("unpaid fines");
        assertThatCode(() -> service.requireNoUnpaidFines("u-2")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("The unpaid-fine check runs in the read-only transaction it declares (BR-23)")
    void testCheckRunsInItsOwnTransaction() {
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        ProxyFactory proxy = new ProxyFactory(service);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));

        ((FineService) proxy.getProxy()).requireNoUnpaidFines("u-2");

        ArgumentCaptor<TransactionDefinition> definition = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactions).getTransaction(definition.capture());
        assertThat(definition.getValue().isReadOnly()).isTrue();
    }
}
