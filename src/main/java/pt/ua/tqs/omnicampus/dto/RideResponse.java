package pt.ua.tqs.omnicampus.dto;

import java.time.Instant;

import pt.ua.tqs.omnicampus.domain.Ride;
import pt.ua.tqs.omnicampus.domain.RideStatus;

/** A ride with its bike, where it started, and when it must end ({@code dueAt}). */
public record RideResponse(
    String id, String bikeId, String frameNumber, String reservationId, String fromTerminalId, Instant startedAt,
    Instant dueAt, RideStatus status
) {
    public static RideResponse of(Ride ride) {
        return new RideResponse(ride.getId(), ride.getBike().getId(), ride.getBike().getFrameNumber(),
            ride.getReservationId(), ride.getFromTerminal().getId(), ride.getStartedAt(), ride.getDueAt(),
            ride.getStatus());
    }
}
