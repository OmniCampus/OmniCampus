package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.domain.AvailabilityCriteria;

/** BR-04: the one place where fresh telemetry and enough battery are decided, for reservations and the dashboard. */
class AvailabilityCriteriaTest {

    private static final AvailabilityCriteria CRITERIA =
        new AvailabilityCriteria(Instant.parse("2026-12-14T09:55:00Z"), 20);

    @ParameterizedTest(name = "last telemetry at {0} -> fresh: {1}")
    @DisplayName("Telemetry is fresh only after the limit; a bike that never reported is not fresh")
    @CsvSource({", false", "2026-12-14T09:54:59Z, false", "2026-12-14T09:55:00Z, false", "2026-12-14T09:55:01Z, true"})
    void testFresh(Instant lastTelemetryAt, boolean fresh) {
        assertThat(CRITERIA.isFresh(lastTelemetryAt)).isEqualTo(fresh);
    }

    @ParameterizedTest(name = "battery {0} -> enough: {1}")
    @DisplayName("A battery at the threshold is enough; below it, or never reported, it is not")
    @CsvSource({", false", "19, false", "20, true", "21, true"})
    void testBattery(Integer batteryPct, boolean enough) {
        assertThat(CRITERIA.hasBattery(batteryPct)).isEqualTo(enough);
    }
}
