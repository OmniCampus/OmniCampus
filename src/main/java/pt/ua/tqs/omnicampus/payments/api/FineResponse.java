package pt.ua.tqs.omnicampus.payments.api;

import java.math.BigDecimal;
import java.time.Instant;

import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.FineStatus;
import pt.ua.tqs.omnicampus.payments.domain.FineType;

/** A fine as its user sees it; {@code payable} says whether they can pay it with their card (SCRUM-61). */
public record FineResponse(String id, FineType type, BigDecimal amount, String reason, String rideId, String planId,
                           String reservationId, FineStatus status, Instant createdAt, boolean payable) {

    public static FineResponse of(Fine fine) {
        return new FineResponse(fine.getId(), fine.getType(), fine.getAmount(), fine.getReason(), fine.getRideId(),
            fine.getPlanId(), fine.getReservationId(), fine.getStatus(), fine.getCreatedAt(), fine.isPayableByCard());
    }
}
