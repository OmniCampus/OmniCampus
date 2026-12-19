package pt.ua.tqs.omnicampus.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.SplittableRandom;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FleetSimulationTest {

    private static final Instant NOW = Instant.parse("2026-11-26T10:00:00Z");
    // About 1 km apart, north to south.
    private static final TerminalSpec LIBRARY = new TerminalSpec("library", "Library", 40.6300, -8.6600, 2, false);
    private static final TerminalSpec ENGINEERING = new TerminalSpec("engineering", "Engineering", 40.6390, -8.6600, 1, false);
    private static final TerminalSpec BROKEN = new TerminalSpec("broken", "Broken", 40.6350, -8.6650, 2, true);

    /** No departures and no faults, so only what the test sets up happens. */
    private static final SimulationSettings QUIET = SimulationSettings.defaults().withDeparturesPerHour(0).withFaultsPerHour(0);

    private static FleetSimulation simulation(SimulationSettings settings, SimulatedBike... bikes) {
        return new FleetSimulation(List.of(LIBRARY, ENGINEERING, BROKEN), List.of(bikes), settings, new SplittableRandom(7));
    }

    @Test
    @DisplayName("Bikes are docked at the terminals in turn, up to their docks; the rest start riding")
    void testInitialPlacement() {
        FleetConfig fleet = new FleetConfig("UVS-", 6, List.of(LIBRARY, ENGINEERING));

        FleetSimulation sim = FleetSimulation.create(fleet, QUIET, new SplittableRandom(1));

        assertThat(sim.dockedAt(LIBRARY)).isEqualTo(2);
        assertThat(sim.dockedAt(ENGINEERING)).isEqualTo(1);
        assertThat(sim.bikes()).filteredOn(b -> !b.isDocked()).hasSize(3).allMatch(b -> b.destination() != null);
        assertThat(sim.bikes()).allSatisfy(b -> assertThat(b.battery()).isBetween(40.0, 100.0));
    }

    @Test
    @DisplayName("A riding bike loses battery and moves towards its destination")
    void testRidingDrains() {
        SimulatedBike bike = SimulatedBike.ridingFrom("UVS-0001", 80, LIBRARY, ENGINEERING);
        FleetSimulation sim = simulation(QUIET, bike);

        sim.advance(Duration.ofMinutes(1), NOW);

        assertThat(bike.battery()).isCloseTo(79.5, within(1e-9));
        assertThat(bike.isDocked()).isFalse();
        assertThat(bike.latitude()).isBetween(LIBRARY.latitude(), ENGINEERING.latitude());
    }

    @Test
    @DisplayName("A bike that reaches a terminal with a free dock docks there and locks")
    void testArrivalDocks() {
        SimulatedBike bike = SimulatedBike.ridingFrom("UVS-0001", 80, LIBRARY, ENGINEERING);
        FleetSimulation sim = simulation(QUIET, bike);

        // 1 km at 15 km/h takes 4 minutes.
        sim.advance(Duration.ofMinutes(5), NOW);

        assertThat(bike.terminal()).isEqualTo(ENGINEERING);
        assertThat(bike.destination()).isNull();
        TelemetryMessage telemetry = bike.telemetry(NOW.toString());
        assertThat(telemetry.terminalId()).isEqualTo("engineering");
        assertThat(telemetry.locked()).isTrue();
        assertThat(telemetry.lat()).isEqualTo(ENGINEERING.latitude());
    }

    @Test
    @DisplayName("A bike that reaches a full terminal rides on to another one")
    void testFullTerminalReroutes() {
        SimulatedBike parked = SimulatedBike.dockedAt("UVS-0001", 90, ENGINEERING);
        SimulatedBike arriving = SimulatedBike.ridingFrom("UVS-0002", 90, LIBRARY, ENGINEERING);
        FleetSimulation sim = simulation(QUIET, parked, arriving);

        sim.advance(Duration.ofMinutes(5), NOW);

        assertThat(sim.dockedAt(ENGINEERING)).isEqualTo(1);
        assertThat(arriving.terminal()).isNotEqualTo(ENGINEERING);
        assertThat(arriving.isDocked() ? arriving.terminal() : arriving.destination()).isIn(LIBRARY, BROKEN);
    }

    @Test
    @DisplayName("A docked bike charges until 100 % and then stops reporting charging (BR-10)")
    void testDockedCharges() {
        SimulatedBike bike = SimulatedBike.dockedAt("UVS-0001", 50, LIBRARY);
        FleetSimulation sim = simulation(QUIET, bike);

        sim.advance(Duration.ofMinutes(10), NOW);
        assertThat(bike.battery()).isCloseTo(55.0, within(1e-9));
        assertThat(bike.telemetry(NOW.toString()).charging()).isTrue();

        sim.advance(Duration.ofHours(5), NOW);
        assertThat(bike.battery()).isEqualTo(100.0);
        assertThat(bike.telemetry(NOW.toString()).charging()).isFalse();
        assertThat(bike.telemetry(NOW.toString()).batteryPct()).isEqualTo(100);
    }

    @Test
    @DisplayName("At a terminal with a faulty charger the bike reports charging but its battery does not rise (BR-10)")
    void testFaultyChargerDoesNotCharge() {
        SimulatedBike bike = SimulatedBike.dockedAt("UVS-0001", 50, BROKEN);
        FleetSimulation sim = simulation(QUIET, bike);

        sim.advance(Duration.ofMinutes(61), NOW);

        assertThat(bike.battery()).isEqualTo(50.0);
        assertThat(bike.telemetry(NOW.toString()).charging()).isTrue();
    }

    @Test
    @DisplayName("Docked bikes leave for another terminal, but not below the minimum battery")
    void testDepartures() {
        SimulationSettings busy = QUIET.withDeparturesPerHour(1_000);
        SimulatedBike charged = SimulatedBike.dockedAt("UVS-0001", 90, LIBRARY);
        SimulatedBike flat = SimulatedBike.dockedAt("UVS-0002", 5, BROKEN);
        FleetSimulation sim = simulation(busy, charged, flat);

        sim.advance(Duration.ofSeconds(30), NOW);

        assertThat(charged.isDocked()).isFalse();
        assertThat(charged.destination()).isNotEqualTo(LIBRARY);
        assertThat(charged.telemetry(NOW.toString()).terminalId()).isNull();
        assertThat(charged.telemetry(NOW.toString()).locked()).isFalse();
        assertThat(flat.terminal()).isEqualTo(BROKEN);
    }

    @Test
    @DisplayName("With a single terminal, bikes stay docked")
    void testSingleTerminalNoDepartures() {
        SimulatedBike bike = SimulatedBike.dockedAt("UVS-0001", 90, LIBRARY);
        FleetSimulation sim = new FleetSimulation(List.of(LIBRARY), List.of(bike), QUIET.withDeparturesPerHour(1_000),
            new SplittableRandom(3));

        sim.advance(Duration.ofMinutes(5), NOW);

        assertThat(bike.terminal()).isEqualTo(LIBRARY);
    }

    @Test
    @DisplayName("Faults are reported with the bike, the time and a fault code; with a zero rate there are none")
    void testFaults() {
        SimulatedBike bike = SimulatedBike.dockedAt("UVS-0001", 90, LIBRARY);

        List<FaultEvent> none = simulation(QUIET, bike).advance(Duration.ofHours(10), NOW);
        List<FaultEvent> faults = simulation(QUIET.withFaultsPerHour(3_600), bike).advance(Duration.ofSeconds(10), NOW);

        assertThat(none).isEmpty();
        assertThat(faults).singleElement().satisfies(event -> {
            assertThat(event.vehicleId()).isEqualTo("UVS-0001");
            assertThat(event.timestamp()).isEqualTo("2026-11-26T10:00:00Z");
            assertThat(event.type()).isEqualTo(FaultEvent.FAULT);
            assertThat(event.code()).isIn((Object[]) FaultCode.values());
        });
    }

    @Test
    @DisplayName("Long advances are split into short steps")
    void testStepsAreShort() {
        SimulatedBike bike = SimulatedBike.dockedAt("UVS-0001", 90, LIBRARY);

        // 10 steps of 10 s, each with an almost certain fault.
        List<FaultEvent> faults = simulation(QUIET.withFaultsPerHour(100_000), bike).advance(Duration.ofSeconds(100), NOW);

        assertThat(FleetSimulation.MAX_STEP).isEqualTo(Duration.ofSeconds(10));
        assertThat(faults).hasSize(10);
    }

    @Test
    @DisplayName("One telemetry message per bike, all with the same timestamp")
    void testTelemetrySnapshot() {
        FleetSimulation sim = FleetSimulation.create(FleetConfig.defaultFleet(), QUIET, new SplittableRandom(5));

        List<TelemetryMessage> messages = sim.telemetry(NOW);

        assertThat(messages).hasSize(20).extracting(TelemetryMessage::timestamp).containsOnly("2026-11-26T10:00:00Z");
        assertThat(messages).extracting(TelemetryMessage::vehicleId).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("A simulation needs at least one terminal")
    void testNeedsTerminals() {
        List<TerminalSpec> none = List.of();
        List<SimulatedBike> bikes = List.of();
        var random = new SplittableRandom();

        assertThatThrownBy(() -> new FleetSimulation(none, bikes, QUIET, random))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Battery stays between 0 % and 100 %")
    void testBatteryBounds() {
        SimulatedBike riding = SimulatedBike.ridingFrom("UVS-0001", 0.2, LIBRARY, ENGINEERING);
        SimulatedBike over = SimulatedBike.dockedAt("UVS-0002", 120, LIBRARY);

        riding.drain(1);

        assertThat(riding.battery()).isZero();
        assertThat(over.battery()).isEqualTo(100.0);
    }

    @Test
    @DisplayName("A bike that runs out of battery while every dock is taken stops where it is, locked")
    void testFlatBikeStops() {
        TerminalSpec north = new TerminalSpec("north", "North", 40.6390, -8.6600, 1, false);
        TerminalSpec south = new TerminalSpec("south", "South", 40.6300, -8.6600, 1, false);
        SimulatedBike flat = SimulatedBike.ridingFrom("UVS-0003", 0.5, south, north);
        FleetSimulation sim = new FleetSimulation(List.of(north, south),
            List.of(SimulatedBike.dockedAt("UVS-0001", 90, north), SimulatedBike.dockedAt("UVS-0002", 90, south), flat),
            QUIET, new SplittableRandom(7));

        sim.advance(Duration.ofMinutes(2), NOW);
        TelemetryMessage stopped = flat.telemetry(NOW.toString());
        sim.advance(Duration.ofHours(1), NOW);

        assertThat(stopped.batteryPct()).isZero();
        assertThat(stopped.locked()).isTrue();
        assertThat(stopped.charging()).isFalse();
        assertThat(stopped.terminalId()).isNull();
        assertThat(flat.telemetry(NOW.toString())).isEqualTo(stopped);
    }

    @Test
    @DisplayName("A bike that stopped without battery is taken to a free dock, where it charges")
    void testFlatBikeIsCollected() {
        SimulatedBike flat = SimulatedBike.ridingFrom("UVS-0001", 0, LIBRARY, ENGINEERING);
        FleetSimulation sim = simulation(QUIET, flat);

        sim.advance(Duration.ofMinutes(1), NOW);

        assertThat(flat.isDocked()).isTrue();
        assertThat(flat.battery()).isPositive();
    }

    @Test
    @DisplayName("With more bikes than docks, the extra ones stop instead of riding forever")
    void testMoreBikesThanDocks() {
        FleetConfig fleet = FleetConfig.defaultFleet().withBikes(100);
        int docks = fleet.terminals().stream().mapToInt(TerminalSpec::docks).sum();
        FleetSimulation sim = FleetSimulation.create(fleet, QUIET, new SplittableRandom(11));

        // From 100 %, a battery lasts 200 minutes of riding.
        sim.advance(Duration.ofMinutes(201), NOW);

        assertThat(sim.telemetry(NOW)).filteredOn(t -> t.terminalId() != null).hasSize(docks);
        assertThat(sim.telemetry(NOW)).filteredOn(t -> t.terminalId() == null).hasSize(100 - docks)
            .allSatisfy(t -> assertThat(t.locked()).isTrue());
    }

    @ParameterizedTest(name = "seed {0}")
    @ValueSource(longs = {1, 2, 3, 4, 5, 6, 7, 8})
    @DisplayName("A bike that starts riding heads for another terminal, not the one it starts at")
    void testFirstDestination(long seed) {
        FleetConfig fleet = new FleetConfig("UVS-", 4, List.of(LIBRARY, ENGINEERING));

        FleetSimulation sim = FleetSimulation.create(fleet, QUIET, new SplittableRandom(seed));

        assertThat(sim.bikes()).filteredOn(b -> !b.isDocked()).singleElement().satisfies(b -> {
            assertThat(b.latitude()).isEqualTo(ENGINEERING.latitude());
            assertThat(b.destination()).isEqualTo(LIBRARY);
        });
    }
}
