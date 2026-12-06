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

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.Reservation;
import pt.ua.tqs.omnicampus.domain.ReservationPeriod;
import pt.ua.tqs.omnicampus.domain.ReservationStatus;
import pt.ua.tqs.omnicampus.domain.Terminal;

/** Cancelling a reservation and releasing a no-show (SCRUM-48, BR-09). */
class ReservationCancelTest {

    private static final Instant START = Instant.parse("2026-12-07T14:00:00Z");
    private static final ReservationPeriod PERIOD = new ReservationPeriod(START, START.plus(Duration.ofMinutes(90)));
    private static final Duration NO_SHOW_AFTER = Duration.ofMinutes(15);
    private final Terminal library = new Terminal("t-1", "Library", 12, 40.63, -8.65);

    private Bike reservedBike() {
        Bike bike = Bike.register("b-1", "UVS-0048", BikeType.E_BIKE, BikeUsage.SHORT, library);
        ReflectionTestUtils.setField(bike, "state", BikeState.RESERVED);
        return bike;
    }

    private Reservation reservation(Bike bike) {
        return Reservation.confirm("r-1", "u-1", bike, PERIOD, START.minus(Duration.ofHours(1)));
    }

    @ParameterizedTest(name = "{0} s before the start")
    @DisplayName("A reservation cancelled before its start time is CANCELLED and its bike is AVAILABLE again (BR-09)")
    @CsvSource({"3600", "1"})
    void testCancelBeforeStart(long secondsBefore) {
        Bike bike = reservedBike();
        Reservation reservation = reservation(bike);

        reservation.cancel(START.minusSeconds(secondsBefore));

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CANCELLED);
        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
    }

    @ParameterizedTest(name = "{0} s after the start")
    @DisplayName("From its start time on, a reservation can no longer be cancelled (BR-09)")
    @CsvSource({"0", "60", "900"})
    void testCancelFromTheStart(long secondsAfter) {
        Bike bike = reservedBike();
        Reservation reservation = reservation(bike);

        assertThatThrownBy(() -> reservation.cancel(START.plusSeconds(secondsAfter)))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("reservation can only be cancelled before its start time");
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(bike.getState()).isEqualTo(BikeState.RESERVED);
    }

    @Test
    @DisplayName("A ride in progress cannot be cancelled, only ended at a terminal")
    void testCancelStarted() {
        Reservation reservation = reservation(reservedBike());
        reservation.start(START.plus(Duration.ofMinutes(5)));

        assertThatThrownBy(() -> reservation.cancel(START.plus(Duration.ofMinutes(10))))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("a ride in progress cannot be cancelled");
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.STARTED);
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("A reservation already cancelled or expired cannot be cancelled again")
    @EnumSource(value = ReservationStatus.class, names = {"CANCELLED", "NO_SHOW"})
    void testCancelInactive(ReservationStatus status) {
        Reservation reservation = reservation(reservedBike());
        ReflectionTestUtils.setField(reservation, "status", status);

        assertThatThrownBy(() -> reservation.cancel(START.minus(Duration.ofMinutes(30))))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("reservation is no longer active");
        assertThat(reservation.getStatus()).isEqualTo(status);
    }

    @ParameterizedTest(name = "{0} s after the start -> overdue={1}")
    @DisplayName("A confirmed reservation is overdue once 15 minutes have passed since its start time (BR-09)")
    @CsvSource({"-60, false", "0, false", "899, false", "900, true", "3600, true"})
    void testOverdue(long secondsAfter, boolean overdue) {
        Reservation reservation = reservation(reservedBike());

        assertThat(reservation.isOverdue(START.plusSeconds(secondsAfter), NO_SHOW_AFTER)).isEqualTo(overdue);
    }

    @Test
    @DisplayName("Only a confirmed reservation can be overdue: a started one never is")
    void testStartedNeverOverdue() {
        Reservation reservation = reservation(reservedBike());
        reservation.start(START.plus(Duration.ofMinutes(14)));

        assertThat(reservation.isOverdue(START.plus(Duration.ofHours(2)), NO_SHOW_AFTER)).isFalse();
    }

    @Test
    @DisplayName("An overdue reservation expires as NO_SHOW and releases its bike (BR-09)")
    void testExpire() {
        Bike bike = reservedBike();
        Reservation reservation = reservation(bike);

        reservation.expire(START.plus(NO_SHOW_AFTER), NO_SHOW_AFTER);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.NO_SHOW);
        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
    }

    @Test
    @DisplayName("A reservation still inside its 15 minutes does not expire")
    void testExpireTooEarly() {
        Bike bike = reservedBike();
        Reservation reservation = reservation(bike);
        Instant early = START.plus(NO_SHOW_AFTER).minusSeconds(1);

        assertThatThrownBy(() -> reservation.expire(early, NO_SHOW_AFTER)).isInstanceOf(IllegalStateException.class);
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(bike.getState()).isEqualTo(BikeState.RESERVED);
    }

    @Test
    @DisplayName("A released bike with a ticket opened while it was reserved goes to MAINTENANCE, not back to service (BR-26)")
    void testReleaseWithOpenTicket() {
        Bike bike = reservedBike();
        bike.ticketOpened();
        Reservation reservation = reservation(bike);

        reservation.cancel(START.minus(Duration.ofMinutes(30)));

        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Only a RESERVED bike can be released")
    @EnumSource(value = BikeState.class, names = "RESERVED", mode = EnumSource.Mode.EXCLUDE)
    void testReleaseNotReserved(BikeState state) {
        Bike bike = reservedBike();
        ReflectionTestUtils.setField(bike, "state", state);

        assertThatThrownBy(bike::release).isInstanceOf(IllegalStateException.class);
        assertThat(bike.getState()).isEqualTo(state);
    }
}
