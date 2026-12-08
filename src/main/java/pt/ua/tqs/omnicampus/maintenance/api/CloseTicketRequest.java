package pt.ua.tqs.omnicampus.maintenance.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** What the technician did to repair the bike (SCRUM-78). */
public record CloseTicketRequest(@NotBlank @Size(max = 500) String resolution) {
}
