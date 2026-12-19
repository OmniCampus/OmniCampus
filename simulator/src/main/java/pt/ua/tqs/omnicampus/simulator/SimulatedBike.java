package pt.ua.tqs.omnicampus.simulator;

import java.util.Objects;

/**
 * One bike of the simulated fleet: docked at a terminal (locked, charging), riding to a destination terminal
 * (unlocked, draining), or stranded without battery on the way (locked, no terminal). Positions move in a straight
 * line, which is close enough on a campus.
 */
public final class SimulatedBike {

    private static final double KM_PER_DEGREE_LAT = 110.574;
    private static final double KM_PER_DEGREE_LON_AT_EQUATOR = 111.320;
    private static final double FULL = 100.0;

    private final String id;
    private double battery;
    private double latitude;
    private double longitude;
    private TerminalSpec terminal;
    private TerminalSpec destination;

    private SimulatedBike(String id, double battery, double latitude, double longitude) {
        this.id = Objects.requireNonNull(id);
        this.battery = Math.clamp(battery, 0.0, FULL);
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public static SimulatedBike dockedAt(String id, double battery, TerminalSpec terminal) {
        SimulatedBike bike = new SimulatedBike(id, battery, terminal.latitude(), terminal.longitude());
        bike.terminal = terminal;
        return bike;
    }

    public static SimulatedBike ridingFrom(String id, double battery, TerminalSpec from, TerminalSpec to) {
        SimulatedBike bike = new SimulatedBike(id, battery, from.latitude(), from.longitude());
        bike.destination = Objects.requireNonNull(to);
        return bike;
    }

    public boolean isDocked() {
        return terminal != null;
    }

    /** Whether the battery ran out on the way: the bike stays where it is until it is taken to a dock. */
    public boolean isStranded() {
        return !isDocked() && battery <= 0.0;
    }

    public boolean isCharging() {
        return isDocked() && battery < FULL;
    }

    void charge(double pct) {
        battery = Math.min(FULL, battery + pct);
    }

    void drain(double pct) {
        battery = Math.max(0.0, battery - pct);
    }

    void depart(TerminalSpec to) {
        terminal = null;
        destination = Objects.requireNonNull(to);
    }

    void rerouteTo(TerminalSpec to) {
        destination = Objects.requireNonNull(to);
    }

    void dock(TerminalSpec at) {
        terminal = at;
        destination = null;
        latitude = at.latitude();
        longitude = at.longitude();
    }

    /** Rides up to {@code km} towards the destination; returns whether the bike reached it. */
    boolean rideTowardsDestination(double km) {
        double kmPerDegreeLon = KM_PER_DEGREE_LON_AT_EQUATOR * Math.cos(Math.toRadians(latitude));
        double dLat = destination.latitude() - latitude;
        double dLon = destination.longitude() - longitude;
        double distance = Math.hypot(dLat * KM_PER_DEGREE_LAT, dLon * kmPerDegreeLon);
        if (distance <= km) {
            latitude = destination.latitude();
            longitude = destination.longitude();
            return true;
        }
        double fraction = km / distance;
        latitude += dLat * fraction;
        longitude += dLon * fraction;
        return false;
    }

    public TelemetryMessage telemetry(String timestamp) {
        return new TelemetryMessage(id, timestamp, (int) Math.floor(battery), isCharging(), latitude, longitude,
            isDocked() ? terminal.id() : null, isDocked() || isStranded());
    }

    public String id() {
        return id;
    }

    public double battery() {
        return battery;
    }

    public TerminalSpec terminal() {
        return terminal;
    }

    public TerminalSpec destination() {
        return destination;
    }

    public double latitude() {
        return latitude;
    }

    public double longitude() {
        return longitude;
    }
}
