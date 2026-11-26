package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.Terminal;

class BikeTest {

    private static final Instant NOW = Instant.parse("2026-11-26T10:00:00Z");
    private static final Duration FRESH = Duration.ofMinutes(5);

    private final Terminal library = new Terminal("t-1", "Library", 12, 40.63, -8.65);

    @Test
    @DisplayName("A new bike starts in MAINTENANCE at its terminal (BR-26)")
    void testNewBikeStartsInMaintenance() {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.SHORT, library);

        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);
        assertThat(bike.getTerminal()).isSameAs(library);
        assertThat(bike.getFrameNumber()).isEqualTo("UVS-0042");
        assertThat(bike.getLatitude()).isEqualTo(library.getLatitude());
        assertThat(bike.getLongitude()).isEqualTo(library.getLongitude());
        assertThat(bike.getBatteryPct()).isNull();
        assertThat(bike.isLocked()).isTrue();
        assertThat(bike.isCharging()).isFalse();
        assertThat(bike.getType()).isEqualTo(BikeType.E_BIKE);
        assertThat(bike.getUsage()).isEqualTo(BikeUsage.SHORT);
    }

    @ParameterizedTest(name = "\"{0}\" -> \"{1}\"")
    @DisplayName("Frame numbers are trimmed and upper-cased, so case does not make them distinct")
    @CsvSource(delimiter = '|', value = {
        "UVS-0042|UVS-0042",
        "uvs-0042|UVS-0042",
        "'  Uvs-0042 '|UVS-0042"
    })
    void testFrameNumberIsNormalised(String raw, String expected) {
        assertThat(Bike.normaliseFrameNumber(raw)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}, {1} -> offered={2}")
    @DisplayName("Only an AVAILABLE bike of the short-reservation pool is offered for short use (BR-04)")
    @CsvSource({
        "AVAILABLE, SHORT, true",
        "AVAILABLE, PLAN, false",
        "RESERVED, SHORT, false",
        "IN_USE, SHORT, false",
        "MAINTENANCE, SHORT, false",
        "RETIRED, SHORT, false",
        "RESERVED, PLAN, false",
        "MAINTENANCE, PLAN, false"
    })
    void testAvailableForShortUse(BikeState state, BikeUsage usage, boolean offered) {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, usage, library);
        // The lifecycle commands that change the state are SCRUM-72.
        ReflectionTestUtils.setField(bike, "state", state);
        ReflectionTestUtils.setField(bike, "lastTelemetryAt", NOW);

        assertThat(bike.isAvailableForShortUse(NOW.minus(FRESH))).isEqualTo(offered);
    }

    @ParameterizedTest(name = "telemetry {0} s old -> offered={1}")
    @DisplayName("An AVAILABLE short-use bike is offered only while its telemetry is less than 5 minutes old (BR-04)")
    @CsvSource({"0, true", "299, true", "300, false", "301, false"})
    void testTelemetryFreshness(long ageSeconds, boolean offered) {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.SHORT, library);
        ReflectionTestUtils.setField(bike, "state", BikeState.AVAILABLE);
        ReflectionTestUtils.setField(bike, "lastTelemetryAt", NOW.minusSeconds(ageSeconds));

        assertThat(bike.isAvailableForShortUse(NOW.minus(FRESH))).isEqualTo(offered);
    }

    @Test
    @DisplayName("A bike that never sent telemetry is not offered (BR-04)")
    void testNoTelemetryNotOffered() {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.SHORT, library);
        ReflectionTestUtils.setField(bike, "state", BikeState.AVAILABLE);

        assertThat(bike.getLastTelemetryAt()).isNull();
        assertThat(bike.isAvailableForShortUse(NOW.minus(FRESH))).isFalse();
    }
}
