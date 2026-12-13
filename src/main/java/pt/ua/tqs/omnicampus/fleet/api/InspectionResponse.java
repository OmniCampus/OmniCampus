package pt.ua.tqs.omnicampus.fleet.api;

import java.math.BigDecimal;
import java.util.List;

import pt.ua.tqs.omnicampus.payments.api.FineResponse;
import pt.ua.tqs.omnicampus.plans.domain.DepositStatus;

/**
 * The inspection of a returned bike (SCRUM-60): the user who had it last, the ride or plan inspected and the damage
 * fines. For a plan, what was left of its deposit and whether it went back; both are null for a ride.
 */
public record InspectionResponse(String bikeId, String userId, String rideId, String planId, List<FineResponse> fines,
                                 BigDecimal depositRefund, DepositStatus depositStatus) {
}
