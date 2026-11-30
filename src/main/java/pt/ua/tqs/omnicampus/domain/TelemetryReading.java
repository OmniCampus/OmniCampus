package pt.ua.tqs.omnicampus.domain;

import java.time.Instant;

/**
 * One telemetry reading of a bike, whatever adapter it came from (SCRUM-81). The bike is identified by its frame
 * number; {@code terminalId} is null while the bike is away from a terminal, and then the position is required.
 * Readings with impossible values cannot be built, so every adapter discards them the same way (BR-32).
 */
public record TelemetryReading(String frameNumber, Instant timestamp, int batteryPct, boolean charging,
                               Double latitude, Double longitude, String terminalId, boolean locked) {

    public TelemetryReading {
        if (frameNumber == null || frameNumber.isBlank()) {
            throw new IllegalArgumentException("the bike id is missing");
        }
        if (timestamp == null) {
            throw new IllegalArgumentException("the timestamp is missing");
        }
        if (batteryPct < 0 || batteryPct > 100) {
            throw new IllegalArgumentException("battery must be between 0 and 100, got " + batteryPct);
        }
        if (latitude != null && !(latitude >= -90 && latitude <= 90)) {
            throw new IllegalArgumentException("latitude must be between -90 and 90, got " + latitude);
        }
        if (longitude != null && !(longitude >= -180 && longitude <= 180)) {
            throw new IllegalArgumentException("longitude must be between -180 and 180, got " + longitude);
        }
        if ((latitude == null) != (longitude == null)) {
            throw new IllegalArgumentException("latitude and longitude come together");
        }
        if (terminalId != null && terminalId.isBlank()) {
            terminalId = null;
        }
        if (terminalId == null && latitude == null) {
            throw new IllegalArgumentException("a reading needs a terminal or a position");
        }
    }
}
