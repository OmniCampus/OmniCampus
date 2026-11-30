package pt.ua.tqs.omnicampus.dto;

import java.time.Instant;

import pt.ua.tqs.omnicampus.domain.Ride;
import pt.ua.tqs.omnicampus.domain.RideStatus;

/**
 * A ride with its bike, where it started, and when it must end ({@code dueAt}). Once ended, where and when, how long
 * it took and its overtime, in started minutes (SCRUM-47).
 */
public record RideResponse(
    String id, String bikeId, String frameNumber, String reservationId, String planId, String fromTerminalId,
    Instant startedAt, Instant dueAt, RideStatus status, Instant endedAt, String toTerminalId, Long durationMinutes,
    Integer overtimeMinutes
) {
    public static RideResponse of(Ride ride) {
        String to = ride.getToTerminal() == null ? null : ride.getToTerminal().getId();
        return new RideResponse(ride.getId(), ride.getBike().getId(), ride.getBike().getFrameNumber(),
            ride.getReservationId(), ride.getPlanId(), ride.getFromTerminal().getId(), ride.getStartedAt(), ride.getDueAt(),
            ride.getStatus(), ride.getEndedAt(), to, ride.getDurationMinutes(), ride.getOvertimeMinutes());
    }
}
