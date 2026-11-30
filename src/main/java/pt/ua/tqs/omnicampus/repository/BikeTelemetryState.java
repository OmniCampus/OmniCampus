package pt.ua.tqs.omnicampus.repository;

import java.time.Instant;

/** What telemetry needs to know about a bike before applying a reading: where it is docked and its battery. */
public record BikeTelemetryState(String id, String terminalId, Integer batteryPct, Instant batteryRoseAt) {
}
