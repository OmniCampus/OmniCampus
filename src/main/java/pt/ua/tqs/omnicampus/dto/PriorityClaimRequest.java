package pt.ua.tqs.omnicampus.dto;

import jakarta.validation.constraints.NotNull;

import pt.ua.tqs.omnicampus.domain.PriorityCriterion;

/** A criterion the end user declares (SCRUM-67); it starts PENDING. */
public record PriorityClaimRequest(@NotNull PriorityCriterion criterion) {}
