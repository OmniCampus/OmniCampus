package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.InvalidRequestException;
import pt.ua.tqs.omnicampus.domain.NoShowRecorded;
import pt.ua.tqs.omnicampus.domain.Reservation;
import pt.ua.tqs.omnicampus.domain.ReservationAccessDeniedException;
import pt.ua.tqs.omnicampus.domain.ReservationPeriod;
import pt.ua.tqs.omnicampus.domain.ReservationStatus;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.RideStatus;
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

class ReservationServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-26T13:00:00Z");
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
        Duration.ofMinutes(15));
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

    private Bike availableBike() {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.SHORT, LIBRARY);
        ReflectionTestUtils.setField(bike, "state", BikeState.AVAILABLE);
        ReflectionTestUtils.setField(bike, "lastTelemetryAt", NOW.minusSeconds(30));
        ReflectionTestUtils.setField(bike, "batteryPct", 80);
        return bike;
    }

    private static ReservationRequest request(String bikeId) {
        return new ReservationRequest(bikeId, NOW.plus(Duration.ofHours(1)), NOW.plus(Duration.ofMinutes(150)));
    }

    private Bike givenUserAndBike() {
        Bike bike = availableBike();
        when(users.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(ines));
        when(bikes.findById("b-1")).thenReturn(Optional.of(bike));
        return bike;
    }

    @Test
    @DisplayName("An available bike is reserved: the bike becomes RESERVED and the reservation is confirmed")
    void testReserve() {
        Bike bike = givenUserAndBike();

        ReservationResponse response = service.reserve(EMAIL, request("b-1"));

        assertThat(response.status()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(response.bikeId()).isEqualTo("b-1");
        assertThat(response.frameNumber()).isEqualTo("UVS-0042");
        assertThat(response.terminalId()).isEqualTo("t-1");
        assertThat(bike.getState()).isEqualTo(BikeState.RESERVED);
        verify(bikes).saveAndFlush(bike);
        verify(reservations).saveAndFlush(any(Reservation.class));
    }

    @Test
    @DisplayName("A user with an active reservation cannot reserve another bike (BR-07)")
    void testOneActivePerUser() {
        Bike bike = givenUserAndBike();
        when(reservations.existsByUserIdAndStatus("u-1", ReservationStatus.CONFIRMED)).thenReturn(true);

        assertThatThrownBy(() -> service.reserve(EMAIL, request("b-1")))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("user already has an active reservation or ride");
        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
        verify(reservations, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("A reservation whose end is not after its start is rejected as invalid input without a field name")
    void testEndNotAfterStart() {
        when(users.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(ines));
        ReservationRequest backwards = new ReservationRequest("b-1", NOW.plus(Duration.ofHours(2)),
            NOW.plus(Duration.ofHours(1)));

        assertThatThrownBy(() -> service.reserve(EMAIL, backwards))
            .isInstanceOf(InvalidRequestException.class)
            .hasMessage("end must be after start");
    }

    @Test
    @DisplayName("Reserving asks the payments module's one unpaid-fine check, and the bike stays available (BR-23)")
    void testUnpaidFineBlocksReservation() {
        Bike bike = givenUserAndBike();
        doThrow(new BusinessRuleViolationException("unpaid fines")).when(fines).requireNoUnpaidFines("u-1");

        assertThatThrownBy(() -> service.reserve(EMAIL, request("b-1")))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("unpaid fines");
        verify(fines).requireNoUnpaidFines("u-1");
        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
        verify(reservations, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("The plan unpaid-fine check expires an overdue no-show before refusing the plan (BR-09, BR-23)")
    void testExpireNoShowBeforeUnpaidFineCheck() {
        Bike bike = availableBike();
        ReflectionTestUtils.setField(bike, "state", BikeState.RESERVED);
        Reservation overdue = Reservation.confirm("r-1", "u-1", bike,
            new ReservationPeriod(NOW.minus(Duration.ofMinutes(20)), NOW.plus(Duration.ofMinutes(40))),
            NOW.minus(Duration.ofMinutes(30)));
        when(reservations.findIdByUserIdAndStatusStartedBy("u-1", ReservationStatus.CONFIRMED,
            NOW.minus(Duration.ofMinutes(15)))).thenReturn(Optional.of("r-1"));
        when(reservations.findByIdWithBike("r-1")).thenReturn(Optional.of(overdue));
        when(policy.noShowWindow()).thenReturn(Duration.ofDays(30));
        when(reservations.countByUserIdAndStatusAndStartAtGreaterThanEqual("u-1", ReservationStatus.NO_SHOW,
            NOW.minus(Duration.ofDays(30)))).thenReturn(3L);
        doThrow(new BusinessRuleViolationException("unpaid fines")).when(fines).requireNoUnpaidFines("u-1");

        assertThatThrownBy(() -> service.expireNoShowAndRequireNoUnpaidFines("u-1"))
            .isInstanceOf(BusinessRuleViolationException.class).hasMessage("unpaid fines");

        assertThat(overdue.getStatus()).isEqualTo(ReservationStatus.NO_SHOW);
        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
        verify(events).publishEvent(new NoShowRecorded("r-1", "u-1", 3));
    }

    @Test
    @DisplayName("A user with a ride in progress cannot reserve a bike (BR-07, SCRUM-46)")
    void testRideInProgressBlocksReservation() {
        Bike bike = givenUserAndBike();
        when(rides.existsByUserIdAndStatus("u-1", RideStatus.IN_PROGRESS)).thenReturn(true);

        assertThatThrownBy(() -> service.reserve(EMAIL, request("b-1")))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("user already has an active reservation or ride");
        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
    }

    @Test
    @DisplayName("The period is checked before the bike (BR-06)")
    void testPeriodChecked() {
        givenUserAndBike();
        ReservationRequest tooLong = new ReservationRequest("b-1", NOW.plusSeconds(60), NOW.plus(Duration.ofHours(3)));

        assertThatThrownBy(() -> service.reserve(EMAIL, tooLong)).hasMessage("maximum duration exceeded");
        verify(bikes, never()).findById(any());
    }

    @Test
    @DisplayName("A bike that is not available is not reserved (BR-04)")
    void testBikeNotAvailable() {
        Bike bike = givenUserAndBike();
        ReflectionTestUtils.setField(bike, "state", BikeState.MAINTENANCE);

        assertThatThrownBy(() -> service.reserve(EMAIL, request("b-1"))).hasMessage("bike is no longer available");
        verify(bikes, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Losing the race on the bike's version is a 409 'bike is no longer available' (BR-08)")
    void testOptimisticLockLost() {
        givenUserAndBike();
        when(bikes.saveAndFlush(any())).thenThrow(new ObjectOptimisticLockingFailureException(Bike.class, "b-1"));

        assertThatThrownBy(() -> service.reserve(EMAIL, request("b-1")))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("bike is no longer available");
    }

    @Test
    @DisplayName("The active-bike and active-user indexes are reported as the rules they protect")
    void testUniqueIndexes() {
        givenUserAndBike();
        when(reservations.saveAndFlush(any()))
            .thenThrow(violation("duplicate key value violates unique constraint \"uq_reservations_active_bike\""))
            .thenThrow(violation("duplicate key value violates unique constraint \"uq_reservations_active_user\""))
            .thenThrow(violation("insert or update on table \"reservations\" violates foreign key constraint"));

        assertThatThrownBy(() -> service.reserve(EMAIL, request("b-1"))).hasMessage("bike is no longer available");
        ReflectionTestUtils.setField(bikes.findById("b-1").orElseThrow(), "state", BikeState.AVAILABLE);
        assertThatThrownBy(() -> service.reserve(EMAIL, request("b-1")))
            .hasMessage("user already has an active reservation or ride");
        ReflectionTestUtils.setField(bikes.findById("b-1").orElseThrow(), "state", BikeState.AVAILABLE);
        assertThatThrownBy(() -> service.reserve(EMAIL, request("b-1"))).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("An unknown bike or user is a 404")
    void testNotFound() {
        when(users.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(ines));
        when(bikes.findById("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reserve(EMAIL, request("nope")))
            .isInstanceOf(ResourceNotFoundException.class).hasMessage("bike not found");
        assertThatThrownBy(() -> service.reserve("ghost@uvs.example", request("b-1")))
            .isInstanceOf(ResourceNotFoundException.class).hasMessage("user not found");
    }

    @Test
    @DisplayName("A user's reservations are listed with their bikes")
    void testListFor() {
        Bike bike = availableBike();
        bike.reserve(new AvailabilityRules(Duration.ofMinutes(5), 20).at(NOW));
        Reservation reservation = Reservation.confirm("r-1", "u-1", bike,
            new ReservationPeriod(NOW.plusSeconds(3600), NOW.plusSeconds(7200)), NOW);
        when(reservations.findByUserIdWithBike("u-1")).thenReturn(List.of(reservation));

        assertThat(service.listFor("u-1")).singleElement()
            .satisfies(r -> assertThat(r.id()).isEqualTo("r-1"))
            .satisfies(r -> assertThat(r.start()).isEqualTo(NOW.plusSeconds(3600)));
    }

    @Test
    @DisplayName("An end user can list their own reservations")
    void testOwnReservations() {
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(ines));

        assertThat(service.list(EMAIL, "u-1")).isEmpty();
        assertThat(service.list(EMAIL, null)).isEmpty();
        verify(reservations, times(2)).findByUserIdWithBike("u-1");
    }

    @Test
    @DisplayName("Reading another user's reservations is refused in the service (BR-02)")
    void testOtherUsersReservationsRejected() {
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(ines));

        assertThatThrownBy(() -> service.list(EMAIL, "other"))
            .isInstanceOf(ReservationAccessDeniedException.class)
            .hasMessage("cannot access another user's reservations");
    }

    @Test
    @DisplayName("An admin can list any user's reservations")
    void testAdminReadsAnyone() {
        when(users.findByEmail("admin@uvs.example"))
            .thenReturn(Optional.of(new AppUser("a-1", "admin@uvs.example", "hash", "Admin", Role.ADMIN)));

        assertThat(service.list("admin@uvs.example", "u-1")).isEmpty();
        verify(reservations).findByUserIdWithBike("u-1");
    }

    @Test
    @DisplayName("An unknown caller is refused rather than served someone else's data")
    void testUnknownCallerRejected() {
        when(users.findByEmail("missing@uvs.example")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.list("missing@uvs.example", null))
            .isInstanceOf(ReservationAccessDeniedException.class);
    }

    private static DataIntegrityViolationException violation(String message) {
        return new DataIntegrityViolationException("x", new RuntimeException(message));
    }
}
