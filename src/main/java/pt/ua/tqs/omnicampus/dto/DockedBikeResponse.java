package pt.ua.tqs.omnicampus.dto;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeOffer;
import pt.ua.tqs.omnicampus.domain.BikeType;

/** A short-use bike in a dock of a terminal, as the terminal details show it (SCRUM-43). */
public record DockedBikeResponse(String id, String frameNumber, BikeType type, Integer batteryPct, boolean charging,
                                 BikeOffer offer, boolean reservable) {

    public static DockedBikeResponse of(Bike bike, BikeOffer offer) {
        return new DockedBikeResponse(bike.getId(), bike.getFrameNumber(), bike.getType(), bike.getBatteryPct(),
            bike.isCharging(), offer, offer.isReservable());
    }
}
