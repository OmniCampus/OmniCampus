package pt.ua.tqs.omnicampus.payments.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The client manager's decision on a contest, always with a reply the user reads (SCRUM-63, BR-24). */
public record ContestDecisionRequest(
    @NotNull Boolean accepted,
    @NotBlank @Size(max = 255, message = "must have at most 255 characters") String reply
) {
}
