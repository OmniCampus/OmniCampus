package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import pt.ua.tqs.omnicampus.domain.AvailabilityCriteria;
import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeOffer;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.Terminal;

/** How a docked bike is shown in the terminal details (SCRUM-43, BR-04). */
class BikeOfferTest {

    private static final Instant NOW = Instant.parse("2026-12-07T13:00:00Z");
    private static final AvailabilityCriteria CRITERIA = new AvailabilityCriteria(NOW.minus(Duration.ofMinutes(5)), 20);
    private final Terminal library = new Terminal("t-1", "Library", 12, 40.63, -8.65);

    private Bike bike(BikeState state, Integer battery, long telemetryAgeSeconds) {
        return bike(BikeUsage.SHORT, state, battery, false, telemetryAgeSeconds);
    }

    private Bike bike(BikeUsage usage, BikeState state, Integer battery, boolean charging, long telemetryAgeSeconds) {
        Bike bike = Bike.register("b-1", "UVS-0043", BikeType.E_BIKE, usage, library);
        ReflectionTestUtils.setField(bike, "state", state);
        ReflectionTestUtils.setField(bike, "batteryPct", battery);
        ReflectionTestUtils.setField(bike, "charging", charging);
        ReflectionTestUtils.setField(bike, "lastTelemetryAt", NOW.minusSeconds(telemetryAgeSeconds));
        return bike;
    }

    @ParameterizedTest(name = "battery {0}%, charging {1} -> {2}")
    @DisplayName("A free bike is AVAILABLE from the threshold up (BR-04); below it, CHARGING or NOT_CHARGING by its flag (BR-10)")
    @CsvSource({"100, false, AVAILABLE", "20, false, AVAILABLE", "20, true, AVAILABLE", "19, true, CHARGING",
        "0, true, CHARGING", "19, false, NOT_CHARGING", "0, false, NOT_CHARGING"})
    void testBatteryThreshold(int battery, boolean charging, BikeOffer offer) {
        assertThat(BikeOffer.of(bike(BikeUsage.SHORT, BikeState.AVAILABLE, battery, charging, 10), CRITERIA))
            .isEqualTo(offer);
    }

    @ParameterizedTest(name = "telemetry {0} s old -> {1}")
    @DisplayName("A bike whose telemetry is too old has NO_RECENT_TELEMETRY: its battery and position are not known (BR-04)")
    @CsvSource({"299, AVAILABLE", "300, NO_RECENT_TELEMETRY"})
    void testFreshness(long age, BikeOffer offer) {
        assertThat(BikeOffer.of(bike(BikeState.AVAILABLE, 80, age), CRITERIA)).isEqualTo(offer);
    }

    @Test
    @DisplayName("A bike that never reported its battery has NO_RECENT_TELEMETRY")
    void testUnknownBattery() {
        assertThat(BikeOffer.of(bike(BikeState.AVAILABLE, null, 10), CRITERIA)).isEqualTo(BikeOffer.NO_RECENT_TELEMETRY);
    }

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @DisplayName("Every other docked bike says why it cannot be taken: reserved, in maintenance or held for plans")
    @CsvSource({"SHORT, RESERVED, RESERVED", "SHORT, MAINTENANCE, IN_MAINTENANCE", "PLAN, AVAILABLE, PLAN_BIKE",
        "PLAN, RESERVED, RESERVED", "SHORT, RETIRED, UNAVAILABLE", "SHORT, IN_USE, UNAVAILABLE"})
    void testOtherBikes(BikeUsage usage, BikeState state, BikeOffer offer) {
        assertThat(BikeOffer.of(bike(usage, state, 90, false, 10), CRITERIA)).isEqualTo(offer);
    }
}
