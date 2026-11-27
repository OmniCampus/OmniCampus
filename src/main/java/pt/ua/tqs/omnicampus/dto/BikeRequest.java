package pt.ua.tqs.omnicampus.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;

public record BikeRequest(
    // ASCII only and at most 64 characters once trimmed: upper-casing keeps that length, so it fits VARCHAR(64).
    @NotBlank
    @Pattern(regexp = "\\s*[A-Za-z0-9-]{1,64}\\s*",
        message = "must be 1 to 64 letters, digits or hyphens")
    String frameNumber,
    @NotNull BikeType type,
    @NotNull BikeUsage usage,
    @NotBlank String terminalId
) {}
