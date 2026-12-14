package pt.ua.tqs.omnicampus.payments.api;

import java.math.BigDecimal;
import java.time.Instant;

import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.FineStatus;
import pt.ua.tqs.omnicampus.payments.domain.FineType;

/**
 * A fine as its user sees it; {@code payable} says whether they can pay it with their card (SCRUM-61),
 * {@code contestable} whether they can still contest it, and {@code contest} is null until they do (SCRUM-63).
 */
public record FineResponse(String id, FineType type, BigDecimal amount, String reason, String rideId, String planId,
                           String reservationId, FineStatus status, Instant createdAt, boolean payable,
                           boolean contestable, ContestResponse contest) {

    /** The fine as the answer to an operation on it; only the list of the user's fines offers to contest one. */
    public static FineResponse of(Fine fine) {
        return of(fine, false);
    }

    public static FineResponse of(Fine fine, boolean contestable) {
        return new FineResponse(fine.getId(), fine.getType(), fine.getAmount(), fine.getReason(), fine.getRideId(),
            fine.getPlanId(), fine.getReservationId(), fine.getStatus(), fine.getCreatedAt(), fine.isPayableByCard(),
            contestable, ContestResponse.of(fine.getContest()));
    }
}
