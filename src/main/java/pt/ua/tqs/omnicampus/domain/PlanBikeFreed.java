package pt.ua.tqs.omnicampus.domain;

/**
 * Published by the fleet when a plan bike becomes free (SCRUM-55): the plans module offers it to the first request
 * waiting for its type (BR-17), so the fleet does not depend on the waiting list (Product Specification, modules).
 */
public record PlanBikeFreed(String bikeId, BikeType bikeType) {
}
