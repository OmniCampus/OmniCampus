package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import pt.ua.tqs.omnicampus.domain.AvailabilityCriteria;
import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.Terminal;

class BikeTest {

    private static final Instant NOW = Instant.parse("2026-11-26T10:00:00Z");
    private static final Duration FRESH = Duration.ofMinutes(5);
    private static final AvailabilityCriteria CRITERIA = new AvailabilityCriteria(NOW.minus(FRESH), 20);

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
        ReflectionTestUtils.setField(bike, "batteryPct", 80);

        assertThat(bike.isAvailableForShortUse(CRITERIA)).isEqualTo(offered);
    }

    @ParameterizedTest(name = "telemetry {0} s old -> offered={1}")
    @DisplayName("An AVAILABLE short-use bike is offered only while its telemetry is less than 5 minutes old (BR-04)")
    @CsvSource({"0, true", "299, true", "300, false", "301, false"})
    void testTelemetryFreshness(long ageSeconds, boolean offered) {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.SHORT, library);
        ReflectionTestUtils.setField(bike, "state", BikeState.AVAILABLE);
        ReflectionTestUtils.setField(bike, "lastTelemetryAt", NOW.minusSeconds(ageSeconds));
        ReflectionTestUtils.setField(bike, "batteryPct", 80);

        assertThat(bike.isAvailableForShortUse(CRITERIA)).isEqualTo(offered);
    }

    @Test
    @DisplayName("A bike that never sent telemetry is not offered (BR-04)")
    void testNoTelemetryNotOffered() {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.SHORT, library);
        ReflectionTestUtils.setField(bike, "state", BikeState.AVAILABLE);

        assertThat(bike.getLastTelemetryAt()).isNull();
        assertThat(bike.isAvailableForShortUse(CRITERIA)).isFalse();
    }

    @ParameterizedTest(name = "battery {0}% with threshold 20% -> offered={1}")
    @DisplayName("An AVAILABLE short-use bike with fresh telemetry is offered only at or above the battery threshold (BR-04)")
    @CsvSource({"0, false", "19, false", "20, true", "21, true", "100, true"})
    void testBatteryThreshold(int battery, boolean offered) {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.SHORT, library);
        ReflectionTestUtils.setField(bike, "state", BikeState.AVAILABLE);
        ReflectionTestUtils.setField(bike, "lastTelemetryAt", NOW);
        ReflectionTestUtils.setField(bike, "batteryPct", battery);

        assertThat(bike.isAvailableForShortUse(CRITERIA)).isEqualTo(offered);
    }

    @Test
    @DisplayName("The battery threshold is a parameter of the rule, not a constant (BR-33)")
    void testBatteryThresholdIsConfigurable() {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.SHORT, library);
        ReflectionTestUtils.setField(bike, "state", BikeState.AVAILABLE);
        ReflectionTestUtils.setField(bike, "lastTelemetryAt", NOW);
        ReflectionTestUtils.setField(bike, "batteryPct", 25);

        assertThat(bike.isAvailableForShortUse(new AvailabilityCriteria(NOW.minus(FRESH), 30))).isFalse();
        assertThat(bike.isAvailableForShortUse(new AvailabilityCriteria(NOW.minus(FRESH), 25))).isTrue();
    }

    @Test
    @DisplayName("A bike whose battery was never reported is not offered, even with fresh telemetry (BR-04)")
    void testUnknownBatteryNotOffered() {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.SHORT, library);
        ReflectionTestUtils.setField(bike, "state", BikeState.AVAILABLE);
        ReflectionTestUtils.setField(bike, "lastTelemetryAt", NOW);

        assertThat(bike.isAvailableForShortUse(CRITERIA)).isFalse();
    }

    @Test
    @DisplayName("A plan bike returned at the end of its plan waits in MAINTENANCE for the operator's inspection (SCRUM-53)")
    void testReturnFromPlan() {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.PLAN, library);
        ReflectionTestUtils.setField(bike, "state", BikeState.RESERVED);

        bike.returnFromPlan();

        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);
        assertThat(bike.getTerminal()).isEqualTo(library);
    }

    @Test
    @DisplayName("A returned plan bike is activated only after its inspection, so the deposit is settled (SCRUM-60)")
    void testActivateOnlyAfterTheInspection() {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.PLAN, library);
        ReflectionTestUtils.setField(bike, "state", BikeState.RESERVED);
        bike.returnFromPlan();

        assertThatThrownBy(bike::activate).isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("the returned bike was not inspected yet");
        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);

        bike.inspected();
        bike.activate();
        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
    }

    @Test
    @DisplayName("Closing the last ticket of a returned plan bike leaves it in MAINTENANCE until its inspection (SCRUM-60)")
    void testTicketClosedBeforeTheInspection() {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.PLAN, library);
        ReflectionTestUtils.setField(bike, "state", BikeState.RESERVED);
        bike.returnFromPlan();
        bike.ticketOpened();

        bike.ticketClosed();

        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);
    }

    @Test
    @DisplayName("A plan bike still in use is not returned (SCRUM-53)")
    void testReturnFromPlanInUse() {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.PLAN, library);
        ReflectionTestUtils.setField(bike, "state", BikeState.IN_USE);

        assertThatThrownBy(bike::returnFromPlan).isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("cannot move a bike from IN_USE to MAINTENANCE");
    }
}
