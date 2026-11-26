package pt.ua.tqs.omnicampus.bdd.steps;

import pt.ua.tqs.omnicampus.domain.TelemetryReading;
import pt.ua.tqs.omnicampus.service.TelemetryPort;

/**
 * A second adapter for the telemetry port, used only in tests (SCRUM-81, "Adapter can be replaced"): it turns
 * test messages into readings and calls the port directly, with no broker and no JSON.
 */
public final class InMemoryTelemetryAdapter {

    private final TelemetryPort port;

    public InMemoryTelemetryAdapter(TelemetryPort port) {
        this.port = port;
    }

    public void deliver(TelemetrySteps.Message message) {
        TelemetryReading reading;
        try {
            reading = new TelemetryReading(message.vehicleId(), message.timestamp(), message.batteryPct(),
                message.charging(), message.latitude(), message.longitude(), message.terminalId(), message.locked());
        } catch (IllegalArgumentException e) {
            port.rejectInvalid(e.getMessage());
            return;
        }
        port.accept(reading);
    }
}
