package pt.ua.tqs.omnicampus.plans.api;

import java.time.Instant;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.plans.domain.WaitingListRequest;
import pt.ua.tqs.omnicampus.plans.domain.WaitingStatus;

/** A request in the waiting list, with its position among the requests waiting for the same bike type (SCRUM-54). */
public record WaitingRequestResponse(String id, PlanType planType, BikeType bikeType, WaitingStatus status,
                                     Instant requestedAt, Long position) {

    /** {@code position} is null once the request no longer waits. */
    public static WaitingRequestResponse of(WaitingListRequest request, Long position) {
        return new WaitingRequestResponse(request.getId(), request.getPlanType(), request.getBikeType(),
            request.getStatus(), request.getRequestedAt(), position);
    }
}
