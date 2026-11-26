package pt.ua.tqs.omnicampus.dto;

import java.time.Instant;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** A short reservation request: the bike and the period, as ISO-8601 instants (SCRUM-45). */
public record ReservationRequest(@NotBlank String bikeId, @NotNull Instant start, @NotNull Instant end) {

    /** The end must be after the start; missing times are reported by their own constraints. */
    @AssertTrue(message = "end must be after start")
    public boolean isEndAfterStart() {
        return start == null || end == null || end.isAfter(start);
    }
}
