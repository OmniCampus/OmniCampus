package pt.ua.tqs.omnicampus.fleet.api;

import jakarta.validation.constraints.NotBlank;

/** The terminal the operator moves a bike to (SCRUM-74). */
public record RelocateBikeRequest(@NotBlank String toTerminalId) {
}
