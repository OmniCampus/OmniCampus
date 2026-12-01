package pt.ua.tqs.omnicampus.plans.api;

import jakarta.validation.constraints.NotNull;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;

/** Asks for a plan of a type with a bike of a type (SCRUM-51). */
public record SubscribeRequest(@NotNull PlanType planType, @NotNull BikeType bikeType) {
}
