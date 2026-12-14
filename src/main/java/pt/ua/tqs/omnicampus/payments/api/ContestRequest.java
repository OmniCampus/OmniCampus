package pt.ua.tqs.omnicampus.payments.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Why the user thinks the fine is wrong (SCRUM-63, BR-24). */
public record ContestRequest(
    @NotBlank @Size(max = 255, message = "must have at most 255 characters") String reason
) {
}
