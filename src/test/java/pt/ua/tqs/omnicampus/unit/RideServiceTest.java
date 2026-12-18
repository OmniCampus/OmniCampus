package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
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
import pt.ua.tqs.omnicampus.domain.NearbyTerminal;
import pt.ua.tqs.omnicampus.domain.Reservation;
import pt.ua.tqs.omnicampus.domain.ReservationPeriod;
import pt.ua.tqs.omnicampus.domain.ReservationStatus;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.Ride;
import pt.ua.tqs.omnicampus.domain.RideAccessDeniedException;
import pt.ua.tqs.omnicampus.domain.RideEnded;
import pt.ua.tqs.omnicampus.domain.RideStatus;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.domain.TerminalFullException;
import pt.ua.tqs.omnicampus.domain.UserGroup;
import pt.ua.tqs.omnicampus.dto.EndRideRequest;
import pt.ua.tqs.omnicampus.dto.RideRequest;
import pt.ua.tqs.omnicampus.dto.RideResponse;
import pt.ua.tqs.omnicampus.payments.application.FineService;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.ReservationRepository;
import pt.ua.tqs.omnicampus.repository.RideRepository;
import pt.ua.tqs.omnicampus.plans.application.ActivePlan;
import pt.ua.tqs.omnicampus.plans.application.PlanService;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;
import pt.ua.tqs.omnicampus.service.AvailabilityRules;
import pt.ua.tqs.omnicampus.service.ReservationNoShowExpiry;
import pt.ua.tqs.omnicampus.service.ReservationRules;
import pt.ua.tqs.omnicampus.service.ReservationService;
import pt.ua.tqs.omnicampus.service.RideService;
import pt.ua.tqs.omnicampus.service.TerminalService;

class RideServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T14:05:00Z");
    private static final String EMAIL = "ines.carvalho@uvs.example";
    private static final Terminal LIBRARY = new Terminal("t-1", "Library", 12, 40.63, -8.65);

    private final RideRepository rides = mock(RideRepository.class);
    private final ReservationRepository reservations = mock(ReservationRepository.class);
    private final BikeRepository bikes = mock(BikeRepository.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final TerminalService terminals = mock(TerminalService.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final PlanService plans = mock(PlanService.class);
    private final FineService fines = mock(FineService.class);
    private final PolicyService policy = mock(PolicyService.class);
    private final ReservationRules reservationRules = new ReservationRules(Duration.ofMinutes(120), Duration.ofHours(24),
        Duration.ofMinutes(15));
    private final AvailabilityRules availabilityRules = new AvailabilityRules(Duration.ofMinutes(5), 20);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final ReservationNoShowExpiry noShowExpiry = new ReservationNoShowExpiry(reservations, bikes,
        reservationRules, policy, events, clock);
    private final ReservationService reservationService = new ReservationService(reservations, rides, bikes, users,
        reservationRules, availabilityRules, fines, policy, noShowExpiry, clock);
    private final RideService service = new RideService(rides, reservationService, bikes, users, reservationRules,
        availabilityRules, terminals, plans, events, clock);
    private final AppUser ines = new AppUser("u-1", EMAIL, "hash", "Inês Carvalho", Role.END_USER);

    @BeforeEach
    void allowEveryBikeType() {
        when(policy.allowedBikeTypes(any())).thenReturn(EnumSet.allOf(BikeType.class));
    }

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
    @DisplayName("Starting a ride asks the payments module's one unpaid-fine check, and the bike stays available (BR-23)")
    void testUnpaidFineBlocksRide() {
        signedIn();
        Bike bike = bike("b-1", BikeState.AVAILABLE);
        doThrow(new BusinessRuleViolationException("unpaid fines")).when(fines).requireNoUnpaidFines("u-1");

        assertThatThrownBy(() -> service.start(EMAIL, new RideRequest("b-1")))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("unpaid fines");
        verify(fines).requireNoUnpaidFines("u-1");
        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
        verify(rides, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("An overdue reservation that becomes a fined no-show refuses the ride, and the no-show stays recorded (BR-23)")
    void testNoShowFineBlocksRide() {
        signedIn();
        Bike bike = bike("b-1", BikeState.RESERVED);
        Instant start = NOW.minus(Duration.ofMinutes(20));
        Reservation overdue = Reservation.confirm("r-1", "u-1", bike,
            new ReservationPeriod(start, start.plus(Duration.ofHours(1))), start.minusSeconds(600));
        when(reservations.findIdByUserIdAndStatusStartedBy("u-1", ReservationStatus.CONFIRMED,
            NOW.minus(Duration.ofMinutes(15)))).thenReturn(Optional.of("r-1"));
        when(reservations.findByIdWithBike("r-1")).thenReturn(Optional.of(overdue));
        when(policy.noShowWindow()).thenReturn(Duration.ofDays(30));
        when(reservations.countByUserIdAndStatusAndStartAtGreaterThanEqual("u-1", ReservationStatus.NO_SHOW,
            NOW.minus(Duration.ofDays(30)))).thenReturn(3L);
        doThrow(new BusinessRuleViolationException("unpaid fines")).when(fines).requireNoUnpaidFines("u-1");

        assertThatThrownBy(() -> service.start(EMAIL, new RideRequest("b-1")))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("unpaid fines");

        assertThat(overdue.getStatus()).isEqualTo(ReservationStatus.NO_SHOW);
        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
        verify(rides, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("An immediate use of a bike type its group may not use is refused, and the bike stays available (BR-04)")
    void testBikeTypeNotAllowedForRide() {
        signedIn();
        Bike bike = bike("b-1", BikeState.AVAILABLE);
        ReflectionTestUtils.setField(bike, "type", BikeType.CARGO_BIKE);
        when(policy.allowedBikeTypes(UserGroup.STUDENT)).thenReturn(EnumSet.of(BikeType.E_BIKE));

        assertThatThrownBy(() -> service.start(EMAIL, new RideRequest("b-1")))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("bike type not allowed for your group");
        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
        verify(rides, never()).saveAndFlush(any());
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
    @DisplayName("The holder of a plan rides its bike without a reservation, until the plan ends (BR-13)")
    void testPlanRide() {
        signedIn();
        Bike bike = bike("b-1", BikeState.RESERVED);
        ReflectionTestUtils.setField(bike, "usage", BikeUsage.PLAN);
        Instant planEnds = NOW.plus(Duration.ofDays(20));
        when(plans.activePlanOf("u-1", "b-1")).thenReturn(Optional.of(new ActivePlan("p-1", planEnds)));

        RideResponse ride = service.start(EMAIL, new RideRequest("b-1"));

        assertThat(ride.planId()).isEqualTo("p-1");
        assertThat(ride.reservationId()).isNull();
        assertThat(ride.dueAt()).isEqualTo(planEnds);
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

    // ---- ending a ride (SCRUM-47)

    private static final Terminal ENGINEERING = new Terminal("t-2", "Engineering", 8, 40.632, -8.657);

    private Ride myRide(Instant startedAt) {
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(ines));
        Bike bike = bike("b-1", BikeState.AVAILABLE);
        bike.startRide(new AvailabilityRules(Duration.ofMinutes(5), 20).at(startedAt));
        Ride ride = Ride.start("ride-1", "u-1", bike, LIBRARY, null, startedAt, startedAt.plus(Duration.ofMinutes(120)));
        when(rides.findById("ride-1")).thenReturn(Optional.of(ride));
        return ride;
    }

    @Test
    @DisplayName("Ending my ride docks the bike, closes the ride and publishes its overtime")
    void testEndRide() {
        Ride ride = myRide(NOW.minus(Duration.ofMinutes(150)));
        when(terminals.dockingTerminal("t-2", EMAIL)).thenReturn(ENGINEERING);

        RideResponse ended = service.end(EMAIL, "ride-1", new EndRideRequest("t-2"));

        assertThat(ended.status()).isEqualTo(RideStatus.ENDED);
        assertThat(ended.toTerminalId()).isEqualTo("t-2");
        assertThat(ended.durationMinutes()).isEqualTo(150);
        assertThat(ended.overtimeMinutes()).isEqualTo(30);
        assertThat(ride.getBike().getState()).isEqualTo(BikeState.AVAILABLE);
        assertThat(ride.getBike().getTerminal()).isSameAs(ENGINEERING);
        verify(events).publishEvent(new RideEnded("ride-1", "u-1", 30, NOW));
    }

    @Test
    @DisplayName("Another user's ride cannot be ended (BR-02)")
    void testAnotherUsersRide() {
        myRide(NOW.minus(Duration.ofMinutes(10)));
        when(users.findByEmail("other@uvs.example"))
            .thenReturn(Optional.of(new AppUser("u-2", "other@uvs.example", "hash", "Other", Role.END_USER)));

        assertThatThrownBy(() -> service.end("other@uvs.example", "ride-1", new EndRideRequest("t-2")))
            .isInstanceOf(RideAccessDeniedException.class);
        verify(terminals, never()).dockingTerminal(any(), any());
    }

    @Test
    @DisplayName("A full terminal refuses the bike: the ride stays in progress and nothing is published (BR-05)")
    void testFullTerminal() {
        Ride ride = myRide(NOW.minus(Duration.ofMinutes(10)));
        List<NearbyTerminal> nearest = List.of(new NearbyTerminal("t-3", "Library", 4, 220));
        when(terminals.dockingTerminal("t-2", EMAIL)).thenThrow(new TerminalFullException(nearest));

        assertThatThrownBy(() -> service.end(EMAIL, "ride-1", new EndRideRequest("t-2")))
            .isInstanceOf(TerminalFullException.class)
            .hasMessage("terminal is full")
            .satisfies(e -> assertThat(((TerminalFullException) e).getNearest()).isEqualTo(nearest));
        assertThat(ride.getStatus()).isEqualTo(RideStatus.IN_PROGRESS);
        assertThat(ride.getBike().getState()).isEqualTo(BikeState.IN_USE);
        verify(events, never()).publishEvent(any());
    }

    @Test
    @DisplayName("An ended ride cannot be ended again, also when a concurrent request ended it first")
    void testAlreadyEnded() {
        Ride ride = myRide(NOW.minus(Duration.ofMinutes(10)));
        when(terminals.dockingTerminal("t-2", EMAIL)).thenReturn(ENGINEERING);
        when(bikes.saveAndFlush(any())).thenThrow(new ObjectOptimisticLockingFailureException(Bike.class, "b-1"));

        assertThatThrownBy(() -> service.end(EMAIL, "ride-1", new EndRideRequest("t-2")))
            .hasMessage("ride already ended");
        assertThatThrownBy(() -> service.end(EMAIL, "ride-1", new EndRideRequest("t-2")))
            .hasMessage("ride already ended");
        assertThat(ride.getStatus()).isEqualTo(RideStatus.ENDED);
        assertThatThrownBy(() -> service.end(EMAIL, "nope", new EndRideRequest("t-2")))
            .isInstanceOf(ResourceNotFoundException.class).hasMessage("ride not found");
    }

    private static DataIntegrityViolationException violation(String message) {
        return new DataIntegrityViolationException("x", new RuntimeException(message));
    }
}
