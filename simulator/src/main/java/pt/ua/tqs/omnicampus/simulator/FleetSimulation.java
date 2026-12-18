package pt.ua.tqs.omnicampus.simulator;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * The state of the simulated fleet and how it changes with simulated time. It knows nothing about MQTT:
 * {@link Simulator} publishes what it produces.
 */
public final class FleetSimulation {

    /** Long advances are split into steps of at most this length, so rides and arrivals stay accurate. */
    static final Duration MAX_STEP = Duration.ofSeconds(10);
    private static final double NANOS_PER_HOUR = 3_600_000_000_000.0;
    private static final double MIN_START_BATTERY = 40.0;

    private final List<TerminalSpec> terminals;
    private final List<SimulatedBike> bikes;
    private final SimulationSettings settings;
    private final RandomGenerator random;

    public FleetSimulation(List<TerminalSpec> terminals, List<SimulatedBike> bikes, SimulationSettings settings,
                           RandomGenerator random) {
        if (terminals.isEmpty()) {
            throw new IllegalArgumentException("the simulation needs at least one terminal");
        }
        this.terminals = List.copyOf(terminals);
        this.bikes = List.copyOf(bikes);
        this.settings = settings;
        this.random = random;
    }

    /**
     * Docks the fleet's bikes at its terminals in turn, with batteries between 40 % and 100 %. Bikes that find
     * no free dock start riding to another terminal.
     */
    public static FleetSimulation create(FleetConfig fleet, SimulationSettings settings, RandomGenerator random) {
        List<TerminalSpec> terminals = fleet.terminals();
        int[] docked = new int[terminals.size()];
        List<SimulatedBike> bikes = new ArrayList<>();
        int next = 0;
        for (String id : fleet.bikeIds()) {
            double battery = MIN_START_BATTERY + random.nextDouble() * (100.0 - MIN_START_BATTERY);
            int slot = firstWithFreeDock(terminals, docked, next);
            if (slot < 0) {
                TerminalSpec from = terminals.get(next);
                bikes.add(SimulatedBike.ridingFrom(id, battery, from, anotherTerminal(terminals, from, random)));
            } else {
                docked[slot]++;
                bikes.add(SimulatedBike.dockedAt(id, battery, terminals.get(slot)));
            }
            next = (next + 1) % terminals.size();
        }
        return new FleetSimulation(terminals, bikes, settings, random);
    }

    private static int firstWithFreeDock(List<TerminalSpec> terminals, int[] docked, int start) {
        for (int i = 0; i < terminals.size(); i++) {
            int slot = (start + i) % terminals.size();
            if (docked[slot] < terminals.get(slot).docks()) {
                return slot;
            }
        }
        return -1;
    }

    /** Advances the fleet by {@code elapsed} simulated time and returns the faults that occurred, stamped {@code now}. */
    public List<FaultEvent> advance(Duration elapsed, Instant now) {
        List<FaultEvent> faults = new ArrayList<>();
        Duration remaining = elapsed;
        while (remaining.isPositive()) {
            Duration step = remaining.compareTo(MAX_STEP) > 0 ? MAX_STEP : remaining;
            double hours = step.toNanos() / NANOS_PER_HOUR;
            for (SimulatedBike bike : bikes) {
                move(bike, hours);
                if (happens(settings.faultsPerHour(), hours)) {
                    FaultCode code = FaultCode.values()[random.nextInt(FaultCode.values().length)];
                    faults.add(FaultEvent.fault(bike.id(), now.toString(), code));
                }
            }
            remaining = remaining.minus(step);
        }
        return faults;
    }

    private void move(SimulatedBike bike, double hours) {
        double minutes = hours * 60.0;
        if (bike.isDocked()) {
            if (!bike.terminal().faultyCharger()) {
                bike.charge(settings.chargePctPerMinute() * minutes);
            }
            if (terminals.size() > 1 && bike.battery() >= settings.minBatteryToDepart()
                && happens(settings.departuresPerHour(), hours)) {
                bike.depart(anotherTerminal(terminals, bike.terminal(), random));
            }
            return;
        }
        if (bike.isStranded()) {
            takeToFreeDock(bike);
            return;
        }
        bike.drain(settings.drainPctPerMinute() * minutes);
        if (bike.rideTowardsDestination(settings.speedKmh() * hours)) {
            TerminalSpec destination = bike.destination();
            if (hasFreeDock(destination)) {
                bike.dock(destination);
            } else {
                bike.rerouteTo(anotherTerminal(terminals, destination, random));
            }
        }
    }

    /** Staff take a bike without battery to the first terminal with a free dock; until there is one, it stays put. */
    private void takeToFreeDock(SimulatedBike bike) {
        terminals.stream().filter(this::hasFreeDock).findFirst().ifPresent(bike::dock);
    }

    private boolean hasFreeDock(TerminalSpec terminal) {
        return dockedAt(terminal) < terminal.docks();
    }

    private boolean happens(double ratePerHour, double hours) {
        return ratePerHour > 0 && random.nextDouble() < -Math.expm1(-ratePerHour * hours);
    }

    private static TerminalSpec anotherTerminal(List<TerminalSpec> terminals, TerminalSpec excluded, RandomGenerator random) {
        List<TerminalSpec> others = terminals.stream().filter(t -> !t.id().equals(excluded.id())).toList();
        if (others.isEmpty()) {
            return excluded;
        }
        return others.get(random.nextInt(others.size()));
    }

    long dockedAt(TerminalSpec terminal) {
        return bikes.stream().filter(b -> b.isDocked() && b.terminal().id().equals(terminal.id())).count();
    }

    public List<TelemetryMessage> telemetry(Instant now) {
        String timestamp = now.toString();
        return bikes.stream().map(b -> b.telemetry(timestamp)).toList();
    }

    public List<SimulatedBike> bikes() {
        return bikes;
    }

    public List<TerminalSpec> terminals() {
        return terminals;
    }
}
