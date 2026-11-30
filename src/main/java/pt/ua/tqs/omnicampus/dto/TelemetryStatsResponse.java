package pt.ua.tqs.omnicampus.dto;

import java.util.Map;

import pt.ua.tqs.omnicampus.domain.TelemetryOutcome;

/** Telemetry readings applied, and discarded by reason (BR-32), since the platform started. */
public record TelemetryStatsResponse(long applied, Map<TelemetryOutcome, Long> discarded) {
}
