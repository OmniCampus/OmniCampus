package pt.ua.tqs.omnicampus.maintenance.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;

/** Opens a maintenance ticket for a bike (SCRUM-76). */
public record OpenTicketRequest(@NotBlank String bikeId, @NotNull TicketSeverity severity,
                                @Size(max = 500) String description) {
}
