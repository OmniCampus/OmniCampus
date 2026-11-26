package pt.ua.tqs.omnicampus.dto;

import java.time.Instant;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;

/**
 * A bike with its last known telemetry (SCRUM-81). Battery and reading time are null until the bike first reports;
 * until then its position is the one of the terminal where it was registered.
 */
public record BikeResponse(
    String id, String frameNumber, BikeType type, BikeUsage usage, BikeState state, String terminalId,
    Integer batteryPct, boolean charging, Double latitude, Double longitude, boolean locked, Instant lastTelemetryAt
) {
    public static BikeResponse of(Bike bike) {
        String terminalId = bike.getTerminal() == null ? null : bike.getTerminal().getId();
        return new BikeResponse(bike.getId(), bike.getFrameNumber(), bike.getType(), bike.getUsage(),
            bike.getState(), terminalId, bike.getBatteryPct(), bike.isCharging(), bike.getLatitude(),
            bike.getLongitude(), bike.isLocked(), bike.getLastTelemetryAt());
    }
}
