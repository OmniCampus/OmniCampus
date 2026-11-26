package pt.ua.tqs.omnicampus.dto;

import java.time.Instant;

import pt.ua.tqs.omnicampus.domain.Reservation;
import pt.ua.tqs.omnicampus.domain.ReservationStatus;

/** A reservation with its bike and the terminal where the bike is waiting. */
public record ReservationResponse(
    String id, String bikeId, String frameNumber, String terminalId, Instant start, Instant end, ReservationStatus status
) {
    public static ReservationResponse of(Reservation reservation) {
        var bike = reservation.getBike();
        String terminalId = bike.getTerminal() == null ? null : bike.getTerminal().getId();
        return new ReservationResponse(reservation.getId(), bike.getId(), bike.getFrameNumber(), terminalId,
            reservation.getStartAt(), reservation.getEndAt(), reservation.getStatus());
    }
}
