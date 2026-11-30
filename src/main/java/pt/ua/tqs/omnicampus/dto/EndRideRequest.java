package pt.ua.tqs.omnicampus.dto;

import jakarta.validation.constraints.NotBlank;

/** Ends a ride by docking the bike at a terminal (SCRUM-47). */
public record EndRideRequest(@NotBlank String terminalId) {
}
