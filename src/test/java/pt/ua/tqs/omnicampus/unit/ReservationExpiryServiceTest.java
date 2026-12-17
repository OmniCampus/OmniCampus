package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.NoShowRecorded;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.Reservation;
import pt.ua.tqs.omnicampus.domain.ReservationAccessDeniedException;
import pt.ua.tqs.omnicampus.domain.ReservationPeriod;
import pt.ua.tqs.omnicampus.domain.ReservationStatus;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.dto.ReservationRequest;
import pt.ua.tqs.omnicampus.dto.ReservationResponse;
import pt.ua.tqs.omnicampus.payments.application.FineService;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.ReservationRepository;
import pt.ua.tqs.omnicampus.repository.RideRepository;
import pt.ua.tqs.omnicampus.service.AvailabilityRules;
import pt.ua.tqs.omnicampus.service.ReservationNoShowExpiry;
import pt.ua.tqs.omnicampus.service.ReservationRules;
import pt.ua.tqs.omnicampus.service.ReservationService;

/** Cancelling reservations and expiring no-shows in the reservation service (SCRUM-48, BR-09). */
class ReservationExpiryServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-07T13:00:00Z");
    private static final Duration NO_SHOW_AFTER = Duration.ofMinutes(15);
    private static final String EMAIL = "ines.carvalho@uvs.example";
    private static final Terminal LIBRARY = new Terminal("t-1", "Library", 12, 40.63, -8.65);

    private final ReservationRepository reservations = mock(ReservationRepository.class);
    private final RideRepository rides = mock(RideRepository.class);
    private final BikeRepository bikes = mock(BikeRepository.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final FineService fines = mock(FineService.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final PolicyService policy = mock(PolicyService.class);
    private final ReservationRules reservationRules = new ReservationRules(Duration.ofMinutes(120), Duration.ofHours(24),
        NO_SHOW_AFTER);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final ReservationNoShowExpiry noShowExpiry = new ReservationNoShowExpiry(reservations, bikes,
        reservationRules, policy, events, clock);
    private final ReservationService service = new ReservationService(reservations, rides, bikes, users,
        reservationRules, new AvailabilityRules(Duration.ofMinutes(5), 20), fines, policy, noShowExpiry, clock);
    private final AppUser ines = new AppUser("u-1", EMAIL, "hash", "Inês Carvalho", Role.END_USER);

    @BeforeEach
    void setUpPolicy() {
        when(policy.maxShortReservation()).thenReturn(Duration.ofMinutes(120));
        when(policy.allowedBikeTypes(any())).thenReturn(EnumSet.allOf(BikeType.class));
    }

    private static Bike bike(String id, BikeState state) {
        Bike bike = Bike.register(id, "UVS-" + id, BikeType.E_BIKE, BikeUsage.SHORT, LIBRARY);
        ReflectionTestUtils.setField(bike, "state", state);
        ReflectionTestUtils.setField(bike, "lastTelemetryAt", NOW.minusSeconds(30));
        ReflectionTestUtils.setField(bike, "batteryPct", 80);
        return bike;
    }

    /** A confirmed reservation of user {@code userId} on a RESERVED bike, starting at {@code start}. */
    private static Reservation reservation(String id, String userId, Instant start) {
        return Reservation.confirm(id, userId, bike("b-" + id, BikeState.RESERVED),
            new ReservationPeriod(start, start.plus(Duration.ofHours(1))), start.minus(Duration.ofHours(1)));
    }

    @Test
    @DisplayName("A user cancels their reservation before its start: it is CANCELLED and the bike AVAILABLE again")
    void testCancelOwn() {
        Reservation mine = reservation("r-1", "u-1", NOW.plus(Duration.ofMinutes(30)));
        when(users.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(ines));
        when(reservations.findByIdWithBike("r-1")).thenReturn(Optional.of(mine));

        ReservationResponse response = service.cancel(EMAIL, "r-1");

        assertThat(response.status()).isEqualTo(ReservationStatus.CANCELLED);
        assertThat(mine.getBike().getState()).isEqualTo(BikeState.AVAILABLE);
        verify(reservations).saveAndFlush(mine);
        verify(bikes).saveAndFlush(mine.getBike());
    }

    @Test
    @DisplayName("A user cannot cancel another user's reservation, and it stays CONFIRMED (BR-02)")
    void testCancelOthers() {
        Reservation theirs = reservation("r-2", "u-2", NOW.plus(Duration.ofMinutes(30)));
        when(users.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(ines));
        when(reservations.findByIdWithBike("r-2")).thenReturn(Optional.of(theirs));

        assertThatThrownBy(() -> service.cancel(EMAIL, "r-2")).isInstanceOf(ReservationAccessDeniedException.class);
        assertThat(theirs.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(theirs.getBike().getState()).isEqualTo(BikeState.RESERVED);
        verify(reservations, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Cancelling an unknown reservation is answered with \"reservation not found\"")
    void testCancelUnknown() {
        when(users.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(ines));
        when(reservations.findByIdWithBike("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.cancel(EMAIL, "nope"))
            .isInstanceOf(ResourceNotFoundException.class)
            .hasMessage("reservation not found");
    }

    @Test
    @DisplayName("The no-show check finds the reservations not started 15 minutes after their start (BR-09)")
    void testOverdueNoShows() {
        when(reservations.findIdsByStatusStartedBy(ReservationStatus.CONFIRMED, NOW.minus(NO_SHOW_AFTER)))
            .thenReturn(List.of("r-1", "r-2"));

        assertThat(service.overdueNoShows()).containsExactly("r-1", "r-2");
    }

    @Test
    @DisplayName("An overdue reservation expires as NO_SHOW under its user's lock, and its bike is AVAILABLE (BR-09)")
    void testExpireNoShow() {
        Reservation mine = reservation("r-1", "u-1", NOW.minus(NO_SHOW_AFTER));
        when(reservations.findUserIdById("r-1")).thenReturn(Optional.of("u-1"));
        when(reservations.findByIdWithBike("r-1")).thenReturn(Optional.of(mine));
        when(policy.noShowWindow()).thenReturn(Duration.ofDays(30));
        when(reservations.countByUserIdAndStatusAndStartAtGreaterThanEqual("u-1", ReservationStatus.NO_SHOW,
            NOW.minus(Duration.ofDays(30)))).thenReturn(3L);

        assertThat(service.expireNoShow("r-1")).isTrue();

        InOrder order = inOrder(users, reservations);
        order.verify(users).findByIdForUpdate("u-1");
        order.verify(reservations).findByIdWithBike("r-1");
        assertThat(mine.getStatus()).isEqualTo(ReservationStatus.NO_SHOW);
        assertThat(mine.getBike().getState()).isEqualTo(BikeState.AVAILABLE);
        verify(reservations).saveAndFlush(mine);
        verify(bikes).saveAndFlush(mine.getBike());
        // BR-21: the payments module sees the no-show, with its count in the window, in the same transaction.
        verify(events).publishEvent(new NoShowRecorded("r-1", "u-1", 3));
    }

    @Test
    @DisplayName("A reservation whose ride started while the check ran is left as it is")
    void testExpireNoShowStartedMeanwhile() {
        Reservation mine = reservation("r-1", "u-1", NOW.minus(NO_SHOW_AFTER));
        ReflectionTestUtils.setField(mine, "status", ReservationStatus.STARTED);
        when(reservations.findUserIdById("r-1")).thenReturn(Optional.of("u-1"));
        when(reservations.findByIdWithBike("r-1")).thenReturn(Optional.of(mine));

        assertThat(service.expireNoShow("r-1")).isFalse();

        assertThat(mine.getStatus()).isEqualTo(ReservationStatus.STARTED);
        verify(reservations, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("A reservation that no longer exists is skipped")
    void testExpireNoShowGone() {
        when(reservations.findUserIdById("r-1")).thenReturn(Optional.empty());

        assertThat(service.expireNoShow("r-1")).isFalse();
        verify(users, never()).findByIdForUpdate(any());
    }

    @Test
    @DisplayName("A cancellation that meets a concurrent change of the bike asks the user to try again")
    void testCancelConflict() {
        Reservation mine = reservation("r-1", "u-1", NOW.plus(Duration.ofMinutes(30)));
        when(users.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(ines));
        when(reservations.findByIdWithBike("r-1")).thenReturn(Optional.of(mine));
        when(bikes.saveAndFlush(mine.getBike())).thenThrow(new OptimisticLockingFailureException("bike changed"));

        assertThatThrownBy(() -> service.cancel(EMAIL, "r-1"))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("the reservation changed meanwhile, try again");
    }

    @Test
    @DisplayName("Starting a ride after the 15 minutes finds no reservation: it expired as NO_SHOW (BR-09)")
    void testConfirmedOfOverdue() {
        Reservation mine = reservation("r-1", "u-1", NOW.minus(NO_SHOW_AFTER));
        when(reservations.findIdByUserIdAndStatusStartedBy("u-1", ReservationStatus.CONFIRMED,
            NOW.minus(NO_SHOW_AFTER))).thenReturn(Optional.of("r-1"));
        when(reservations.findByIdWithBike("r-1")).thenReturn(Optional.of(mine));
        when(policy.noShowWindow()).thenReturn(Duration.ofDays(30));
        when(reservations.countByUserIdAndStatusAndStartAtGreaterThanEqual("u-1", ReservationStatus.NO_SHOW,
            NOW.minus(Duration.ofDays(30)))).thenReturn(3L);

        assertThat(service.confirmedOf("u-1")).isEmpty();
        assertThat(mine.getStatus()).isEqualTo(ReservationStatus.NO_SHOW);
        assertThat(mine.getBike().getState()).isEqualTo(BikeState.AVAILABLE);
        verify(reservations, never()).findByUserIdAndStatus(any(), any());
        verify(reservations).saveAndFlush(mine);
        verify(events).publishEvent(new NoShowRecorded("r-1", "u-1", 3));
    }

    @Test
    @DisplayName("Within the 15 minutes the reservation is still the user's, ready for their ride")
    void testConfirmedOfInTime() {
        Reservation mine = reservation("r-1", "u-1", NOW.minus(NO_SHOW_AFTER).plusSeconds(1));
        when(reservations.findIdByUserIdAndStatusStartedBy("u-1", ReservationStatus.CONFIRMED,
            NOW.minus(NO_SHOW_AFTER))).thenReturn(Optional.empty());
        when(reservations.findByUserIdAndStatus("u-1", ReservationStatus.CONFIRMED)).thenReturn(Optional.of(mine));

        assertThat(service.confirmedOf("u-1")).contains(mine);
        assertThat(mine.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
    }

    @Test
    @DisplayName("A user whose reservation became a no-show can reserve again before the next check runs (BR-07)")
    void testReserveAfterNoShow() {
        Reservation old = reservation("r-1", "u-1", NOW.minus(Duration.ofMinutes(20)));
        Bike bike = bike("b-9", BikeState.AVAILABLE);
        when(users.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(ines));
        when(reservations.findIdByUserIdAndStatusStartedBy("u-1", ReservationStatus.CONFIRMED,
            NOW.minus(NO_SHOW_AFTER))).thenReturn(Optional.of("r-1"));
        when(reservations.findByIdWithBike("r-1")).thenReturn(Optional.of(old));
        when(bikes.findById("b-9")).thenReturn(Optional.of(bike));

        ReservationResponse response = service.reserve(EMAIL,
            new ReservationRequest("b-9", NOW.plus(Duration.ofHours(1)), NOW.plus(Duration.ofHours(2))));

        assertThat(old.getStatus()).isEqualTo(ReservationStatus.NO_SHOW);
        assertThat(response.status()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(bike.getState()).isEqualTo(BikeState.RESERVED);
    }
}
