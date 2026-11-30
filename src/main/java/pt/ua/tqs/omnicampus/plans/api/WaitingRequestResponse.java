package pt.ua.tqs.omnicampus.plans.api;

import java.time.Instant;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.plans.domain.WaitingListRequest;
import pt.ua.tqs.omnicampus.plans.domain.WaitingStatus;

/** A request in the waiting list. */
public record WaitingRequestResponse(String id, PlanType planType, BikeType bikeType, WaitingStatus status,
                                     Instant requestedAt) {

    public static WaitingRequestResponse of(WaitingListRequest request) {
        return new WaitingRequestResponse(request.getId(), request.getPlanType(), request.getBikeType(),
            request.getStatus(), request.getRequestedAt());
    }
}
