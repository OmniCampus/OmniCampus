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
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import pt.ua.tqs.omnicampus.domain.ReservationStatus;
import pt.ua.tqs.omnicampus.domain.RideEnded;
import pt.ua.tqs.omnicampus.payments.api.FineResponse;
import pt.ua.tqs.omnicampus.payments.api.NoShowStanding;
import pt.ua.tqs.omnicampus.payments.application.FineRules;
import pt.ua.tqs.omnicampus.payments.application.FineService;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.FineStatus;
import pt.ua.tqs.omnicampus.payments.domain.FineType;
import pt.ua.tqs.omnicampus.payments.infrastructure.FineRepository;
import pt.ua.tqs.omnicampus.repository.ReservationRepository;
import pt.ua.tqs.omnicampus.service.UserService;

class FineServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T16:00:00Z");

    private final FineRepository fines = mock(FineRepository.class);
    private final ReservationRepository reservations = mock(ReservationRepository.class);
    private final UserService users = mock(UserService.class);
    private final FineService service = new FineService(fines,
        new FineRules(new BigDecimal("0.50"), Duration.ofMinutes(15), new BigDecimal("10.00"),
            new BigDecimal("2.00"), 3, 2, Duration.ofDays(30)),
        users, reservations, Clock.fixed(NOW, ZoneOffset.UTC));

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
    @DisplayName("A ride ended in time is not fined")
    void testNoOvertimeNoFine() {
        service.onRideEnded(new RideEnded("ride-1", "u-1", 0, NOW));

        verify(fines, never()).save(any());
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
        when(reservations.countByUserIdAndStatusAndStartAtGreaterThanEqual("u-1", ReservationStatus.NO_SHOW,
            NOW.minus(Duration.ofDays(30)))).thenReturn(3L);

        service.onNoShow("res-3", "u-1");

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
        when(reservations.countByUserIdAndStatusAndStartAtGreaterThanEqual("u-1", ReservationStatus.NO_SHOW,
            NOW.minus(Duration.ofDays(30)))).thenReturn(2L);

        service.onNoShow("res-2", "u-1");

        verify(fines, never()).save(any());
    }

    @Test
    @DisplayName("The user is warned from the second no-show in the window on (BR-21)")
    void testNoShowStanding() {
        when(users.idOf("ines@uvs.example")).thenReturn("u-1");
        when(reservations.countByUserIdAndStatusAndStartAtGreaterThanEqual("u-1", ReservationStatus.NO_SHOW,
            NOW.minus(Duration.ofDays(30)))).thenReturn(2L);

        NoShowStanding standing = service.noShowStanding("ines@uvs.example");

        assertThat(standing.noShowsInWindow()).isEqualTo(2);
        assertThat(standing.warned()).isTrue();
    }

    @Test
    @DisplayName("A single no-show in the window does not warn the user yet (BR-21)")
    void testNoShowStandingNotWarned() {
        when(users.idOf("ines@uvs.example")).thenReturn("u-1");
        when(reservations.countByUserIdAndStatusAndStartAtGreaterThanEqual("u-1", ReservationStatus.NO_SHOW,
            NOW.minus(Duration.ofDays(30)))).thenReturn(1L);

        NoShowStanding standing = service.noShowStanding("ines@uvs.example");

        assertThat(standing.noShowsInWindow()).isEqualTo(1);
        assertThat(standing.warned()).isFalse();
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
    @DisplayName("A user has unpaid fines while any fine of theirs is UNPAID (BR-23)")
    void testHasUnpaidFines() {
        when(fines.existsByUserIdAndStatus("u-1", FineStatus.UNPAID)).thenReturn(true);

        assertThat(service.hasUnpaidFines("u-1")).isTrue();
        assertThat(service.hasUnpaidFines("u-2")).isFalse();
    }
}
