package pt.ua.tqs.omnicampus.dto;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;

public record BikeResponse(
    String id, String frameNumber, BikeType type, BikeUsage usage, BikeState state, String terminalId
) {
    public static BikeResponse of(Bike bike) {
        String terminalId = bike.getTerminal() == null ? null : bike.getTerminal().getId();
        return new BikeResponse(bike.getId(), bike.getFrameNumber(), bike.getType(), bike.getUsage(),
            bike.getState(), terminalId);
    }
}
