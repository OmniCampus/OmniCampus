package pt.ua.tqs.omnicampus.simulator;

/**
 * A terminal of the simulated campus. The id is the terminal id the platform knows, sent as {@code terminalId}
 * in the telemetry of the bikes docked there. A terminal with a faulty charger reports its bikes as charging,
 * but their battery does not rise, so the platform can detect a dock that does not charge (BR-10). The fleet file may
 * leave {@code faultyCharger} out: the charger works.
 */
public record TerminalSpec(String id, String name, double latitude, double longitude, int docks, Boolean faultyCharger) {

    public TerminalSpec {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("terminal id is required");
        }
        if (docks < 1) {
            throw new IllegalArgumentException("terminal " + id + " needs at least one dock");
        }
        faultyCharger = Boolean.TRUE.equals(faultyCharger);
    }
}
