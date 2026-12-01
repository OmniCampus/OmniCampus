package pt.ua.tqs.omnicampus.maintenance.api;

import jakarta.validation.constraints.NotBlank;

/** Assigns a ticket to a technician (SCRUM-77). */
public record AssignTicketRequest(@NotBlank String technicianId) {
}
