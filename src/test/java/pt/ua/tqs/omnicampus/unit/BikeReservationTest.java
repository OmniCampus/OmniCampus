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
import pt.ua.tqs.omnicampus.domain.Terminal;

class BikeReservationTest {

    private static final Instant NOW = Instant.parse("2026-11-26T13:00:00Z");
    private static final AvailabilityCriteria FRESH_SINCE = new AvailabilityCriteria(NOW.minus(Duration.ofMinutes(5)), 20);
    private static final ReservationPeriod PERIOD = new ReservationPeriod(NOW.plusSeconds(3600), NOW.plusSeconds(9000));
    private final Terminal library = new Terminal("t-1", "Library", 12, 40.63, -8.65);

    private Bike bike(BikeState state, BikeUsage usage, Instant lastTelemetry) {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, usage, library);
        ReflectionTestUtils.setField(bike, "state", state);
        ReflectionTestUtils.setField(bike, "lastTelemetryAt", lastTelemetry);
        ReflectionTestUtils.setField(bike, "batteryPct", 80);
        return bike;
    }

    @Test
    @DisplayName("Reserving an available bike moves it to RESERVED (SCRUM-45)")
    void testReserveAvailable() {
        Bike bike = bike(BikeState.AVAILABLE, BikeUsage.SHORT, NOW.minusSeconds(10));

        bike.reserve(FRESH_SINCE);

        assertThat(bike.getState()).isEqualTo(BikeState.RESERVED);
        assertThat(bike.isAvailableForShortUse(FRESH_SINCE)).isFalse();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("A bike that is not AVAILABLE cannot be reserved (BR-04, BR-08)")
    @EnumSource(value = BikeState.class, names = "AVAILABLE", mode = EnumSource.Mode.EXCLUDE)
    void testNotAvailableState(BikeState state) {
        Bike bike = bike(state, BikeUsage.SHORT, NOW.minusSeconds(10));

        assertThatThrownBy(() -> bike.reserve(FRESH_SINCE))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("bike is no longer available");
        assertThat(bike.getState()).isEqualTo(state);
    }

    @ParameterizedTest(name = "usage {0}, telemetry {1} s old -> reservable={2}")
    @DisplayName("Plan bikes and bikes without fresh telemetry cannot be reserved (BR-04)")
    @CsvSource({"SHORT, 299, true", "SHORT, 300, false", "PLAN, 10, false"})
    void testPoolAndFreshness(BikeUsage usage, long age, boolean reservable) {
        Bike bike = bike(BikeState.AVAILABLE, usage, NOW.minusSeconds(age));

        if (reservable) {
            bike.reserve(FRESH_SINCE);
            assertThat(bike.getState()).isEqualTo(BikeState.RESERVED);
        } else {
            assertThatThrownBy(() -> bike.reserve(FRESH_SINCE)).hasMessage("bike is no longer available");
        }
    }

    @ParameterizedTest(name = "battery {0}% -> reservable={1}")
    @DisplayName("A free bike whose battery dropped below the threshold is refused with \"battery too low\" (BR-04)")
    @CsvSource({"19, false", "20, true", "21, true"})
    void testBatteryTooLow(int battery, boolean reservable) {
        Bike bike = bike(BikeState.AVAILABLE, BikeUsage.SHORT, NOW.minusSeconds(10));
        ReflectionTestUtils.setField(bike, "batteryPct", battery);

        if (reservable) {
            bike.reserve(FRESH_SINCE);
            assertThat(bike.getState()).isEqualTo(BikeState.RESERVED);
        } else {
            assertThatThrownBy(() -> bike.reserve(FRESH_SINCE))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("battery too low");
            assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
        }
    }

    @Test
    @DisplayName("A bike that is not free is refused as unavailable, whatever its battery")
    void testNotAvailableBeforeBattery() {
        Bike bike = bike(BikeState.RESERVED, BikeUsage.SHORT, NOW.minusSeconds(10));
        ReflectionTestUtils.setField(bike, "batteryPct", 5);

        assertThatThrownBy(() -> bike.reserve(FRESH_SINCE)).hasMessage("bike is no longer available");
    }

    @Test
    @DisplayName("A reservation is confirmed for a reserved bike, with its period")
    void testConfirm() {
        Bike bike = bike(BikeState.AVAILABLE, BikeUsage.SHORT, NOW);
        bike.reserve(FRESH_SINCE);

        Reservation reservation = Reservation.confirm("r-1", "u-1", bike, PERIOD, NOW);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(reservation.getBike()).isSameAs(bike);
        assertThat(reservation.getUserId()).isEqualTo("u-1");
        assertThat(reservation.getStartAt()).isEqualTo(PERIOD.start());
        assertThat(reservation.getEndAt()).isEqualTo(PERIOD.end());
        assertThat(reservation.getCreatedAt()).isEqualTo(NOW);
        assertThat(reservation.getId()).isEqualTo("r-1");
    }

    @Test
    @DisplayName("A reservation cannot be confirmed for a bike that was not reserved")
    void testConfirmNeedsReservedBike() {
        Bike bike = bike(BikeState.AVAILABLE, BikeUsage.SHORT, NOW);

        assertThatThrownBy(() -> Reservation.confirm("r-1", "u-1", bike, PERIOD, NOW))
            .isInstanceOf(IllegalStateException.class);
    }
}
