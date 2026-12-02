package pt.ua.tqs.omnicampus.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import pt.ua.tqs.omnicampus.domain.PriorityClaimStatus;

/** The client manager's verdict on a claim (SCRUM-67): VERIFIED or REJECTED, with a reason for a rejection. */
public record PriorityDecisionRequest(
    @NotNull PriorityClaimStatus decision,
    @Size(max = 255, message = "must have at most 255 characters") String reason
) {}
