package pt.ua.tqs.omnicampus.simulator;

/**
 * Payload of {@code fleet/{vehicleId}/telemetry} (architecture proposal, 2.3). The timestamp is an ISO-8601
 * instant in UTC; {@code terminalId} is null while the bike is away from a terminal.
 */
public record TelemetryMessage(String vehicleId, String timestamp, int batteryPct, boolean charging,
                               double lat, double lon, String terminalId, boolean locked) {
}
