package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.domain.AvailabilityCriteria;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.fleet.domain.FleetDashboard;
import pt.ua.tqs.omnicampus.fleet.domain.FleetDashboard.BikeRow;
import pt.ua.tqs.omnicampus.fleet.domain.FleetDashboard.StateCount;
import pt.ua.tqs.omnicampus.fleet.domain.FleetDashboard.TerminalRow;
import pt.ua.tqs.omnicampus.fleet.domain.FleetDashboard.TerminalStatus;

/** SCRUM-73: the fleet dashboard computed from the bikes and terminals as they are now. */
class FleetDashboardTest {

    private static final Instant NOW = Instant.parse("2027-03-10T10:00:00Z");
    private static final AvailabilityCriteria CRITERIA = new AvailabilityCriteria(NOW.minus(Duration.ofMinutes(5)), 20);
    private static final Duration NOT_CHARGING_AFTER = Duration.ofMinutes(60);
    private static final TerminalRow LIBRARY = new TerminalRow("t-1", "Library", 8, true);
    private static final TerminalRow RECTORATE = new TerminalRow("t-2", "Rectorate", 3, false);

    private static BikeRow bike(String id, BikeUsage usage, BikeState state, String terminal, Integer battery,
                                Instant telemetry) {
        return new BikeRow(id, "F-" + id, usage, state, terminal, battery, telemetry, null);
    }

    private static BikeRow fresh(String id, BikeUsage usage, BikeState state, String terminal) {
        return bike(id, usage, state, terminal, 80, NOW.minusSeconds(30));
    }

    @Test
    @DisplayName("Bikes are counted per lifecycle state, short-reservation and plan bikes apart")
    void testFleetStates() {
        List<BikeRow> bikes = List.of(fresh("a", BikeUsage.SHORT, BikeState.AVAILABLE, "t-1"),
            fresh("b", BikeUsage.SHORT, BikeState.AVAILABLE, "t-2"), fresh("c", BikeUsage.SHORT, BikeState.IN_USE, null),
            fresh("d", BikeUsage.PLAN, BikeState.AVAILABLE, "t-1"), fresh("e", BikeUsage.PLAN, BikeState.RETIRED, null));

        assertThat(FleetDashboard.states(bikes)).containsExactly(
            new StateCount(BikeUsage.SHORT, BikeState.AVAILABLE, 2), new StateCount(BikeUsage.SHORT, BikeState.IN_USE, 1),
            new StateCount(BikeUsage.PLAN, BikeState.AVAILABLE, 1), new StateCount(BikeUsage.PLAN, BikeState.RETIRED, 1));
    }

    @Test
    @DisplayName("Each terminal shows its docked bikes per state, its occupancy and its docks not charging")
    void testTerminals() {
        BikeRow stuck = new BikeRow("s", "F-s", BikeUsage.SHORT, BikeState.AVAILABLE, "t-2", 60, NOW,
            NOW.minus(NOT_CHARGING_AFTER));
        BikeRow charging = new BikeRow("r", "F-r", BikeUsage.SHORT, BikeState.AVAILABLE, "t-2", 60, NOW,
            NOW.minus(NOT_CHARGING_AFTER).plusSeconds(1));
        List<BikeRow> bikes = List.of(stuck, charging, fresh("m", BikeUsage.PLAN, BikeState.MAINTENANCE, "t-2"),
            fresh("u", BikeUsage.SHORT, BikeState.IN_USE, null));

        List<TerminalStatus> terminals = FleetDashboard.terminals(List.of(LIBRARY, RECTORATE), bikes, NOW,
            NOT_CHARGING_AFTER);

        assertThat(terminals).extracting(TerminalStatus::name).containsExactly("Library", "Rectorate");
        assertThat(terminals).extracting(TerminalStatus::active).containsExactly(true, false);
        TerminalStatus library = terminals.getFirst();
        assertThat(library.docked()).isZero();
        assertThat(library.occupancyPercent()).isEqualByComparingTo("0.00");
        assertThat(library.bikes()).isEmpty();
        TerminalStatus rectorate = terminals.get(1);
        assertThat(rectorate.docked()).isEqualTo(3);
        assertThat(rectorate.occupancyPercent()).isEqualByComparingTo("100.00");
        assertThat(rectorate.notChargingDocks()).isEqualTo(1);
        assertThat(rectorate.bikes()).containsExactly(new StateCount(BikeUsage.SHORT, BikeState.AVAILABLE, 2),
            new StateCount(BikeUsage.PLAN, BikeState.MAINTENANCE, 1));
    }

    @ParameterizedTest(name = "{0} bikes docked at 8 docks -> {1} %")
    @DisplayName("Occupancy is the share of the docks holding a bike, rounded to two decimals")
    @CsvSource({"0, 0.00", "1, 12.50", "3, 37.50", "8, 100.00"})
    void testOccupancy(int docked, String percent) {
        List<BikeRow> bikes = IntStream.range(0, docked)
            .mapToObj(i -> fresh("b" + i, BikeUsage.SHORT, BikeState.AVAILABLE, "t-1")).toList();

        TerminalStatus library = FleetDashboard.terminals(List.of(LIBRARY), bikes, NOW, NOT_CHARGING_AFTER).getFirst();

        assertThat(library.occupancyPercent()).isEqualByComparingTo(percent);
    }

    @ParameterizedTest(name = "battery {0}% -> below the threshold: {1}")
    @DisplayName("Short-use bikes below the reservation threshold are flagged; at the threshold they are not")
    @CsvSource({"0, true", "19, true", "20, false", "100, false"})
    void testBelowThreshold(int battery, boolean flagged) {
        BikeRow bike = bike("a", BikeUsage.SHORT, BikeState.AVAILABLE, "t-1", battery, NOW);

        assertThat(FleetDashboard.belowThreshold(List.of(bike), CRITERIA)).hasSize(flagged ? 1 : 0);
    }

    @Test
    @DisplayName("Plan bikes, retired bikes and bikes that never reported a battery are not flagged as low")
    void testBelowThresholdOnlyShortUse() {
        List<BikeRow> bikes = List.of(bike("p", BikeUsage.PLAN, BikeState.AVAILABLE, "t-1", 5, NOW),
            bike("r", BikeUsage.SHORT, BikeState.RETIRED, null, 5, NOW),
            bike("n", BikeUsage.SHORT, BikeState.MAINTENANCE, "t-1", null, null),
            bike("b", BikeUsage.SHORT, BikeState.IN_USE, null, 12, NOW), bike("a", BikeUsage.SHORT, BikeState.AVAILABLE, "t-1", 3, NOW));

        assertThat(FleetDashboard.belowThreshold(bikes, CRITERIA)).extracting(BikeRow::id).containsExactly("a", "b");
    }

    @ParameterizedTest(name = "last telemetry {0} s ago -> stale: {1}")
    @DisplayName("A bike with no telemetry for more than 5 minutes is flagged; the same limit as BR-04")
    @CsvSource({"299, false", "300, true", "301, true"})
    void testStaleTelemetry(int secondsAgo, boolean stale) {
        BikeRow bike = bike("a", BikeUsage.PLAN, BikeState.IN_USE, null, 50, NOW.minusSeconds(secondsAgo));

        assertThat(FleetDashboard.staleTelemetry(List.of(bike), CRITERIA)).hasSize(stale ? 1 : 0);
    }

    @Test
    @DisplayName("Bikes that never reported come first among the stale ones; retired bikes are left out")
    void testStaleOrder() {
        List<BikeRow> bikes = List.of(bike("old", BikeUsage.SHORT, BikeState.AVAILABLE, "t-1", 50, NOW.minusSeconds(900)),
            bike("never", BikeUsage.SHORT, BikeState.MAINTENANCE, "t-1", null, null),
            bike("older", BikeUsage.SHORT, BikeState.AVAILABLE, "t-1", 50, NOW.minusSeconds(3600)),
            bike("gone", BikeUsage.SHORT, BikeState.RETIRED, null, null, null));

        assertThat(FleetDashboard.staleTelemetry(bikes, CRITERIA)).extracting(BikeRow::id)
            .containsExactly("never", "older", "old");
    }
}
