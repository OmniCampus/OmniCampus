package pt.ua.tqs.omnicampus.plans.application;

import java.time.Instant;

/** A user's active plan of a bike, as other modules see it: the holder rides it until {@code endsAt} (BR-13). */
public record ActivePlan(String planId, Instant endsAt) {
}
