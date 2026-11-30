package pt.ua.tqs.omnicampus.dto;

import jakarta.validation.constraints.NotBlank;

/** Starts a ride on a bike (SCRUM-46): the caller's reservation of that bike, or an immediate use. */
public record RideRequest(@NotBlank String bikeId) {
}
