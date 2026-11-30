package pt.ua.tqs.omnicampus.domain;

import java.time.Instant;

/**
 * Published when a ride ends at a terminal (SCRUM-47). The payments module creates the overtime fine from it (BR-19),
 * so reservations do not depend on payments (Product Specification, modules interaction).
 */
public record RideEnded(String rideId, String userId, int overtimeMinutes, Instant endedAt) {
}
