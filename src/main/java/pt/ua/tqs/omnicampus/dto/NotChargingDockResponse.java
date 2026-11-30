package pt.ua.tqs.omnicampus.dto;

import java.time.Instant;

import pt.ua.tqs.omnicampus.domain.Bike;

/** A dock flagged to the operator as not charging (BR-10): where it is, its bike and since when the battery is flat. */
public record NotChargingDockResponse(
    String terminalId, String terminalName, String bikeId, String frameNumber, Integer batteryPct,
    Instant batteryUnchangedSince
) {
    public static NotChargingDockResponse of(Bike bike) {
        return new NotChargingDockResponse(bike.getTerminal().getId(), bike.getTerminal().getName(), bike.getId(),
            bike.getFrameNumber(), bike.getBatteryPct(), bike.getBatteryRoseAt());
    }
}
