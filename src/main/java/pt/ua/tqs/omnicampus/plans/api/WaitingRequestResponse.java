package pt.ua.tqs.omnicampus.plans.api;

import java.time.Instant;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.plans.domain.WaitingListRequest;
import pt.ua.tqs.omnicampus.plans.domain.WaitingStatus;

/**
 * A request in the waiting list: its priority tier (BR-16), its position among the requests waiting for the same bike
 * type (BR-17), and the bike offered once it is OFFERED, with the deadline to answer the offer (SCRUM-55, SCRUM-56).
 */
public record WaitingRequestResponse(String id, PlanType planType, BikeType bikeType, WaitingStatus status,
                                     Instant requestedAt, int priorityTier, Long position, String offeredBikeId,
                                     Instant offerExpiresAt) {

    /** {@code position} is null once the request no longer waits. */
    public static WaitingRequestResponse of(WaitingListRequest request, Long position) {
        return new WaitingRequestResponse(request.getId(), request.getPlanType(), request.getBikeType(),
            request.getStatus(), request.getRequestedAt(), request.getPriorityTier().rank(), position,
            request.getOfferedBikeId(), request.getOfferExpiresAt());
    }
}
