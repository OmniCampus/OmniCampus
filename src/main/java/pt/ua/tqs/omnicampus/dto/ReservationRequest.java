package pt.ua.tqs.omnicampus.dto;

import java.time.Instant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** A short reservation request: the bike and the period, as ISO-8601 instants (SCRUM-45). */
public record ReservationRequest(@NotBlank String bikeId, @NotNull Instant start, @NotNull Instant end) {
}
