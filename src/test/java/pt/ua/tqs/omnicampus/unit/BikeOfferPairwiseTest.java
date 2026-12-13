package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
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

/**
 * Pairwise testing of bike availability (T7, QA Manual 5.5; SCRUM-27). Five inputs decide how a docked bike is
 * offered (BR-04, BR-10, BR-11), and all their combinations are 240:
 *
 * <pre>
 * state:    AVAILABLE, RESERVED, IN_USE, MAINTENANCE, RETIRED
 * battery:  19, 20, 100, null      (below, at and above the threshold of 20; never reported)
 * age:      10, 299, 300           (seconds since the last telemetry; fresh below 300)
 * usage:    SHORT, PLAN
 * charging: true, false
 * </pre>
 *
 * <p>The 21 cases below cover every pair of values of any two inputs, generated with an all-pairs generator from the
 * model above (PICT gives a set of the same size); the expected offer of each case is the rule as the Product
 * Specification states it. The single-input rules and their boundaries stay in {@link BikeOfferTest}.
 */
class BikeOfferPairwiseTest {

    private static final Instant NOW = Instant.parse("2026-12-08T13:00:00Z");
    private static final AvailabilityCriteria CRITERIA = new AvailabilityCriteria(NOW.minus(Duration.ofMinutes(5)), 20);
    private final Terminal library = new Terminal("t-1", "Library", 12, 40.63, -8.65);

    @ParameterizedTest(name = "{0}, battery {1}, telemetry {2} s old, {3}, charging {4} -> {5}")
    @DisplayName("Every pair of state, battery, telemetry age, usage and charging gives the offer of BR-04")
    @CsvSource(nullValues = "null", value = {
        "AVAILABLE, 100, 10, SHORT, true, AVAILABLE",
        "AVAILABLE, 19, 10, SHORT, true, CHARGING",
        "AVAILABLE, 20, 299, PLAN, false, PLAN_BIKE",
        "AVAILABLE, 20, 300, SHORT, true, NO_RECENT_TELEMETRY",
        "AVAILABLE, null, 10, SHORT, true, NO_RECENT_TELEMETRY",
        "IN_USE, 100, 299, SHORT, true, UNAVAILABLE",
        "IN_USE, 19, 10, SHORT, true, UNAVAILABLE",
        "IN_USE, 20, 10, SHORT, false, UNAVAILABLE",
        "IN_USE, null, 300, PLAN, true, UNAVAILABLE",
        "MAINTENANCE, 100, 300, SHORT, true, IN_MAINTENANCE",
        "MAINTENANCE, 19, 10, PLAN, false, IN_MAINTENANCE",
        "MAINTENANCE, 20, 299, SHORT, true, IN_MAINTENANCE",
        "MAINTENANCE, null, 10, SHORT, true, IN_MAINTENANCE",
        "RESERVED, 100, 300, SHORT, false, RESERVED",
        "RESERVED, 19, 299, PLAN, true, RESERVED",
        "RESERVED, 20, 10, SHORT, true, RESERVED",
        "RESERVED, null, 10, SHORT, true, RESERVED",
        "RETIRED, 100, 10, PLAN, true, UNAVAILABLE",
        "RETIRED, 19, 300, SHORT, true, UNAVAILABLE",
        "RETIRED, 20, 10, SHORT, true, UNAVAILABLE",
        "RETIRED, null, 299, SHORT, false, UNAVAILABLE"
    })
    void testEveryPairOfInputs(BikeState state, Integer battery, long telemetryAgeSeconds, BikeUsage usage,
                               boolean charging, BikeOffer offer) {
        Bike bike = Bike.register("b-1", "UVS-0043", BikeType.E_BIKE, usage, library);
        ReflectionTestUtils.setField(bike, "state", state);
        ReflectionTestUtils.setField(bike, "batteryPct", battery);
        ReflectionTestUtils.setField(bike, "charging", charging);
        ReflectionTestUtils.setField(bike, "lastTelemetryAt", NOW.minusSeconds(telemetryAgeSeconds));

        assertThat(BikeOffer.of(bike, CRITERIA)).isEqualTo(offer);
    }
}
