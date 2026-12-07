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
        Bike bike = Bike.register("b-1", "UVS-0043", BikeType.E_BIKE, BikeUsage.SHORT, library);
        ReflectionTestUtils.setField(bike, "state", state);
        ReflectionTestUtils.setField(bike, "batteryPct", battery);
        ReflectionTestUtils.setField(bike, "lastTelemetryAt", NOW.minusSeconds(telemetryAgeSeconds));
        return bike;
    }

    @ParameterizedTest(name = "battery {0}% -> {1}")
    @DisplayName("A free bike with fresh telemetry is AVAILABLE from the threshold up, CHARGING below it (BR-04)")
    @CsvSource({"100, AVAILABLE", "20, AVAILABLE", "19, CHARGING", "0, CHARGING"})
    void testBatteryThreshold(int battery, BikeOffer offer) {
        assertThat(BikeOffer.of(bike(BikeState.AVAILABLE, battery, 10), CRITERIA)).isEqualTo(offer);
    }

    @ParameterizedTest(name = "telemetry {0} s old -> {1}")
    @DisplayName("A bike whose telemetry is too old is UNAVAILABLE: its battery and position are not known (BR-04)")
    @CsvSource({"299, AVAILABLE", "300, UNAVAILABLE"})
    void testFreshness(long age, BikeOffer offer) {
        assertThat(BikeOffer.of(bike(BikeState.AVAILABLE, 80, age), CRITERIA)).isEqualTo(offer);
        assertThat(BikeOffer.of(bike(BikeState.AVAILABLE, 5, age), CRITERIA))
            .isEqualTo(offer == BikeOffer.AVAILABLE ? BikeOffer.CHARGING : BikeOffer.UNAVAILABLE);
    }

    @Test
    @DisplayName("A bike that never reported its battery is UNAVAILABLE")
    void testUnknownBattery() {
        assertThat(BikeOffer.of(bike(BikeState.AVAILABLE, null, 10), CRITERIA)).isEqualTo(BikeOffer.UNAVAILABLE);
    }

    @Test
    @DisplayName("Only AVAILABLE is reservable")
    void testReservable() {
        assertThat(BikeOffer.AVAILABLE.isReservable()).isTrue();
        assertThat(BikeOffer.CHARGING.isReservable()).isFalse();
        assertThat(BikeOffer.UNAVAILABLE.isReservable()).isFalse();
    }
}
