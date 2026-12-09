package pt.ua.tqs.omnicampus.policy.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The new value of a rule; each rule validates its own form (BR-33). */
public record RuleChangeRequest(@NotBlank @Size(max = 255) String value) {
}
