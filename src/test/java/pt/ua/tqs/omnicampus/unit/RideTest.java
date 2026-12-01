package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;

import pt.ua.tqs.omnicampus.domain.AvailabilityCriteria;
import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.Reservation;
import pt.ua.tqs.omnicampus.domain.ReservationPeriod;
import pt.ua.tqs.omnicampus.domain.ReservationStatus;
import pt.ua.tqs.omnicampus.domain.Ride;
import pt.ua.tqs.omnicampus.domain.RideStatus;
import pt.ua.tqs.omnicampus.domain.Terminal;

/** Starting a ride (SCRUM-46): the bike, the reservation and the ride. */
class RideTest {

    private static final Instant NOW = Instant.parse("2026-11-30T14:05:00Z");
    private static final AvailabilityCriteria CRITERIA = new AvailabilityCriteria(NOW.minus(Duration.ofMinutes(5)), 20);
    private final Terminal library = new Terminal("t-1", "Library", 12, 40.63, -8.65);
    private final Terminal engineering = new Terminal("t-2", "Engineering", 8, 40.632, -8.657);

    private Bike bike(BikeState state) {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.SHORT, library);
        ReflectionTestUtils.setField(bike, "state", state);
        ReflectionTestUtils.setField(bike, "lastTelemetryAt", NOW.minusSeconds(10));
        ReflectionTestUtils.setField(bike, "batteryPct", 80);
        return bike;
    }

    private Reservation reservation(Instant start, Instant end) {
        Bike bike = bike(BikeState.AVAILABLE);
        bike.reserve(CRITERIA);
        return Reservation.confirm("r-1", "u-1", bike, new ReservationPeriod(start, end), start.minusSeconds(3600));
    }

    @Test
    @DisplayName("An immediate ride takes an available bike: IN_USE and out of its dock")
    void testImmediateRide() {
        Bike bike = bike(BikeState.AVAILABLE);

        bike.startRide(CRITERIA);

        assertThat(bike.getState()).isEqualTo(BikeState.IN_USE);
        assertThat(bike.getTerminal()).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Only an available bike can be used immediately (BR-04, BR-08)")
    @EnumSource(value = BikeState.class, names = "AVAILABLE", mode = EnumSource.Mode.EXCLUDE)
    void testImmediateRideNeedsAvailableBike(BikeState state) {
        Bike bike = bike(state);

        assertThatThrownBy(() -> bike.startRide(CRITERIA))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("bike is no longer available");
        assertThat(bike.getState()).isEqualTo(state);
        assertThat(bike.getTerminal()).isSameAs(library);
    }

    @Test
    @DisplayName("A low-battery bike cannot be used immediately (BR-04)")
    void testImmediateRideNeedsBattery() {
        Bike bike = bike(BikeState.AVAILABLE);
        ReflectionTestUtils.setField(bike, "batteryPct", 19);

        assertThatThrownBy(() -> bike.startRide(CRITERIA)).hasMessage("battery too low");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("A reserved ride starts only on a RESERVED bike")
    @EnumSource(value = BikeState.class, names = "RESERVED", mode = EnumSource.Mode.EXCLUDE)
    void testReservedRideNeedsReservedBike(BikeState state) {
        Bike bike = bike(state);

        assertThatThrownBy(bike::startReservedRide).hasMessage("bike is no longer available");
        assertThat(bike.getState()).isEqualTo(state);
    }

    @ParameterizedTest(name = "ride starts {0} s after the reserved start -> {1}")
    @DisplayName("A reservation starts from the start of its period until its end")
    @CsvSource({"-1, reservation has not started yet", "0, STARTED", "300, STARTED", "5399, STARTED",
        "5400, reservation period is over"})
    void testReservationStartWindow(long secondsAfterStart, String expected) {
        Instant start = Instant.parse("2026-11-30T14:00:00Z");
        Reservation reservation = reservation(start, start.plus(Duration.ofMinutes(90)));
        Instant now = start.plusSeconds(secondsAfterStart);

        if ("STARTED".equals(expected)) {
            reservation.start(now);
            assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.STARTED);
        } else {
            assertThatThrownBy(() -> reservation.start(now))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage(expected);
            assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
        }
    }

    @Test
    @DisplayName("A reservation starts only once")
    void testReservationStartsOnce() {
        Instant start = Instant.parse("2026-11-30T14:00:00Z");
        Reservation reservation = reservation(start, start.plus(Duration.ofMinutes(90)));
        reservation.start(NOW);

        assertThatThrownBy(() -> reservation.start(NOW)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("A ride is in progress from its terminal, and due when given")
    void testRideStarts() {
        Bike bike = bike(BikeState.AVAILABLE);
        bike.startRide(CRITERIA);

        Ride ride = Ride.start("ride-1", "u-1", bike, library, "r-1", NOW, NOW.plus(Duration.ofMinutes(85)));

        assertThat(ride.getStatus()).isEqualTo(RideStatus.IN_PROGRESS);
        assertThat(ride.getId()).isEqualTo("ride-1");
        assertThat(ride.getUserId()).isEqualTo("u-1");
        assertThat(ride.getBike()).isSameAs(bike);
        assertThat(ride.getFromTerminal()).isSameAs(library);
        assertThat(ride.getReservationId()).isEqualTo("r-1");
        assertThat(ride.getStartedAt()).isEqualTo(NOW);
        assertThat(ride.getDueAt()).isEqualTo(NOW.plus(Duration.ofMinutes(85)));
    }

    @Test
    @DisplayName("A ride needs a bike in use, docked at a terminal before, and a due time after its start")
    void testRideInvariants() {
        Bike available = bike(BikeState.AVAILABLE);
        Bike inUse = bike(BikeState.AVAILABLE);
        inUse.startRide(CRITERIA);
        Instant due = NOW.plusSeconds(60);

        assertThatThrownBy(() -> Ride.start("x", "u-1", available, library, null, NOW, due))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> Ride.start("x", "u-1", inUse, null, null, NOW, due))
            .hasMessage("bike is no longer available");
        assertThatThrownBy(() -> Ride.start("x", "u-1", inUse, library, null, NOW, NOW))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest(name = "ended {0} s after it was due -> {1} min of overtime")
    @DisplayName("Overtime counts every started minute after the ride was due")
    @CsvSource({"-600, 0", "0, 0", "1, 1", "60, 1", "61, 2", "1800, 30"})
    void testOvertimeMinutes(long secondsLate, int overtime) {
        Ride ride = rideInProgress();
        Instant end = ride.getDueAt().plusSeconds(secondsLate);

        ride.end(engineering, end);

        assertThat(ride.getOvertimeMinutes()).isEqualTo(overtime);
        assertThat(ride.getStatus()).isEqualTo(RideStatus.ENDED);
        assertThat(ride.getEndedAt()).isEqualTo(end);
        assertThat(ride.getToTerminal()).isSameAs(engineering);
    }

    @Test
    @DisplayName("A ride lasts the whole minutes between its start and its end, and ends only once")
    void testDurationAndEndOnce() {
        Ride ride = rideInProgress();
        assertThat(ride.getDurationMinutes()).isNull();

        ride.end(engineering, NOW.plus(Duration.ofMinutes(40)).plusSeconds(30));

        assertThat(ride.getDurationMinutes()).isEqualTo(40);
        assertThatThrownBy(() -> ride.end(engineering, NOW.plus(Duration.ofMinutes(50))))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("ride already ended");
    }

    @Test
    @DisplayName("Docking a bike in use makes it AVAILABLE at that terminal; only a bike in use is docked")
    void testDock() {
        Bike bike = bike(BikeState.AVAILABLE);
        bike.startRide(CRITERIA);

        bike.dock(engineering);

        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
        assertThat(bike.getTerminal()).isSameAs(engineering);
        assertThatThrownBy(() -> bike.dock(library)).isInstanceOf(IllegalStateException.class);
    }

    private Ride rideInProgress() {
        Bike bike = bike(BikeState.AVAILABLE);
        bike.startRide(CRITERIA);
        return Ride.start("ride-1", "u-1", bike, library, null, NOW, NOW.plus(Duration.ofMinutes(120)));
    }

    @Test
    @DisplayName("A plan bike is held for its holder: RESERVED when the plan starts and again when docked (BR-13)")
    void testPlanBike() {
        Bike bike = bike(BikeState.AVAILABLE);
        ReflectionTestUtils.setField(bike, "usage", BikeUsage.PLAN);

        bike.holdForPlan();
        assertThat(bike.getState()).isEqualTo(BikeState.RESERVED);
        bike.startReservedRide();
        bike.dock(engineering);

        assertThat(bike.getState()).isEqualTo(BikeState.RESERVED);
        assertThatThrownBy(bike::holdForPlan).hasMessage("bike is no longer available");
        Bike shortBike = bike(BikeState.AVAILABLE);
        assertThatThrownBy(shortBike::holdForPlan).hasMessage("bike is no longer available");
    }

    @Test
    @DisplayName("A plan ride is due when the plan ends and is never fined for overtime (BR-19 is for short rides)")
    void testPlanRideHasNoOvertime() {
        Bike bike = bike(BikeState.RESERVED);
        ReflectionTestUtils.setField(bike, "usage", BikeUsage.PLAN);
        bike.startReservedRide();
        Ride ride = Ride.startPlanRide("ride-1", "u-1", bike, library, "p-1", NOW, NOW.plus(Duration.ofHours(1)));

        ride.end(engineering, NOW.plus(Duration.ofHours(3)));

        assertThat(ride.getPlanId()).isEqualTo("p-1");
        assertThat(ride.getOvertimeMinutes()).isZero();
    }
}
