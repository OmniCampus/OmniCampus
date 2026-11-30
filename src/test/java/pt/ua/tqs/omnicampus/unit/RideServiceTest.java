package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.Reservation;
import pt.ua.tqs.omnicampus.domain.ReservationPeriod;
import pt.ua.tqs.omnicampus.domain.ReservationStatus;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.Ride;
import pt.ua.tqs.omnicampus.domain.RideStatus;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.dto.RideRequest;
import pt.ua.tqs.omnicampus.dto.RideResponse;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.ReservationRepository;
import pt.ua.tqs.omnicampus.repository.RideRepository;
import pt.ua.tqs.omnicampus.service.AvailabilityRules;
import pt.ua.tqs.omnicampus.service.ReservationRules;
import pt.ua.tqs.omnicampus.service.RideService;

class RideServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T14:05:00Z");
    private static final String EMAIL = "ines.carvalho@uvs.example";
    private static final Terminal LIBRARY = new Terminal("t-1", "Library", 12, 40.63, -8.65);

    private final RideRepository rides = mock(RideRepository.class);
    private final ReservationRepository reservations = mock(ReservationRepository.class);
    private final BikeRepository bikes = mock(BikeRepository.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final RideService service = new RideService(rides, reservations, bikes, users,
        new ReservationRules(Duration.ofMinutes(120)), new AvailabilityRules(Duration.ofMinutes(5), 20),
        Clock.fixed(NOW, ZoneOffset.UTC));
    private final AppUser ines = new AppUser("u-1", EMAIL, "hash", "Inês Carvalho", Role.END_USER);

    private Bike bike(String id, BikeState state) {
        Bike bike = Bike.register(id, "UVS-" + id, BikeType.E_BIKE, BikeUsage.SHORT, LIBRARY);
        ReflectionTestUtils.setField(bike, "state", state);
        ReflectionTestUtils.setField(bike, "lastTelemetryAt", NOW.minusSeconds(30));
        ReflectionTestUtils.setField(bike, "batteryPct", 80);
        when(bikes.findById(id)).thenReturn(Optional.of(bike));
        return bike;
    }

    private Reservation myReservationOf(Bike bike) {
        Instant start = Instant.parse("2026-11-30T14:00:00Z");
        Reservation reservation = Reservation.confirm("r-1", "u-1", bike,
            new ReservationPeriod(start, start.plus(Duration.ofMinutes(90))), start.minusSeconds(600));
        when(reservations.findByUserIdAndStatus("u-1", ReservationStatus.CONFIRMED)).thenReturn(Optional.of(reservation));
        return reservation;
    }

    private void signedIn() {
        when(users.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(ines));
    }

    @Test
    @DisplayName("An immediate use starts now from the bike's terminal and is due after the maximum duration (BR-06)")
    void testImmediateUse() {
        signedIn();
        Bike bike = bike("b-1", BikeState.AVAILABLE);

        RideResponse ride = service.start(EMAIL, new RideRequest("b-1"));

        assertThat(ride.status()).isEqualTo(RideStatus.IN_PROGRESS);
        assertThat(ride.startedAt()).isEqualTo(NOW);
        assertThat(ride.dueAt()).isEqualTo(NOW.plus(Duration.ofMinutes(120)));
        assertThat(ride.fromTerminalId()).isEqualTo("t-1");
        assertThat(ride.reservationId()).isNull();
        assertThat(bike.getState()).isEqualTo(BikeState.IN_USE);
        verify(bikes).saveAndFlush(bike);
        verify(rides).saveAndFlush(any(Ride.class));
    }

    @Test
    @DisplayName("Starting the bike I reserved starts my reservation, due at the end of its period")
    void testReservedRide() {
        signedIn();
        Bike bike = bike("b-1", BikeState.RESERVED);
        Reservation reservation = myReservationOf(bike);

        RideResponse ride = service.start(EMAIL, new RideRequest("b-1"));

        assertThat(ride.reservationId()).isEqualTo("r-1");
        assertThat(ride.dueAt()).isEqualTo(reservation.getEndAt());
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.STARTED);
        assertThat(bike.getState()).isEqualTo(BikeState.IN_USE);
    }

    @Test
    @DisplayName("A bike reserved by someone else cannot be ridden (BR-08)")
    void testReservedBySomeoneElse() {
        signedIn();
        Bike bike = bike("b-1", BikeState.RESERVED);

        assertThatThrownBy(() -> service.start(EMAIL, new RideRequest("b-1")))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("bike is no longer available");
        assertThat(bike.getState()).isEqualTo(BikeState.RESERVED);
        verify(rides, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("A user with a reservation of another bike, or a ride in progress, cannot start a ride (BR-07)")
    void testOneActivePerUser() {
        signedIn();
        myReservationOf(bike("b-1", BikeState.RESERVED));
        Bike other = bike("b-2", BikeState.AVAILABLE);

        assertThatThrownBy(() -> service.start(EMAIL, new RideRequest("b-2")))
            .hasMessage("user already has an active reservation or ride");
        assertThat(other.getState()).isEqualTo(BikeState.AVAILABLE);

        when(rides.existsByUserIdAndStatus("u-1", RideStatus.IN_PROGRESS)).thenReturn(true);
        assertThatThrownBy(() -> service.start(EMAIL, new RideRequest("b-2")))
            .hasMessage("user already has an active reservation or ride");
        verify(bikes, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Losing a concurrent start is a 409, whether on the bike's version or an active-ride index")
    void testConcurrentStartsLost() {
        signedIn();
        Bike bike = bike("b-1", BikeState.AVAILABLE);
        when(bikes.saveAndFlush(any())).thenThrow(new ObjectOptimisticLockingFailureException(Bike.class, "b-1"))
            .thenReturn(bike);
        when(rides.saveAndFlush(any()))
            .thenThrow(violation("duplicate key value violates unique constraint \"uq_rides_active_bike\""))
            .thenThrow(violation("duplicate key value violates unique constraint \"uq_rides_active_user\""))
            .thenThrow(violation("insert or update on table \"rides\" violates foreign key constraint"));

        assertThatThrownBy(() -> service.start(EMAIL, new RideRequest("b-1"))).hasMessage("bike is no longer available");
        ReflectionTestUtils.setField(bike, "state", BikeState.AVAILABLE);
        ReflectionTestUtils.setField(bike, "terminal", LIBRARY);
        assertThatThrownBy(() -> service.start(EMAIL, new RideRequest("b-1"))).hasMessage("bike is no longer available");
        ReflectionTestUtils.setField(bike, "state", BikeState.AVAILABLE);
        ReflectionTestUtils.setField(bike, "terminal", LIBRARY);
        assertThatThrownBy(() -> service.start(EMAIL, new RideRequest("b-1")))
            .hasMessage("user already has an active reservation or ride");
        ReflectionTestUtils.setField(bike, "state", BikeState.AVAILABLE);
        ReflectionTestUtils.setField(bike, "terminal", LIBRARY);
        assertThatThrownBy(() -> service.start(EMAIL, new RideRequest("b-1")))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("An unknown bike or user is a 404")
    void testNotFound() {
        signedIn();
        assertThatThrownBy(() -> service.start(EMAIL, new RideRequest("nope")))
            .isInstanceOf(ResourceNotFoundException.class).hasMessage("bike not found");
        assertThatThrownBy(() -> service.start("ghost@uvs.example", new RideRequest("b-1")))
            .isInstanceOf(ResourceNotFoundException.class).hasMessage("user not found");
        assertThatThrownBy(() -> service.list("ghost@uvs.example"))
            .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("A user lists their own rides")
    void testList() {
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(ines));
        Bike bike = bike("b-1", BikeState.AVAILABLE);
        bike.startRide(new AvailabilityRules(Duration.ofMinutes(5), 20).at(NOW));
        Ride ride = Ride.start("ride-1", "u-1", bike, LIBRARY, null, NOW, NOW.plusSeconds(3600));
        when(rides.findByUserIdWithBike("u-1")).thenReturn(List.of(ride));

        assertThat(service.list(EMAIL)).singleElement().satisfies(r -> assertThat(r.id()).isEqualTo("ride-1"));
    }

    private static DataIntegrityViolationException violation(String message) {
        return new DataIntegrityViolationException("x", new RuntimeException(message));
    }
}
