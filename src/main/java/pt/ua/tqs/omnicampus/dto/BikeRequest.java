package pt.ua.tqs.omnicampus.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;

public record BikeRequest(
    @NotBlank @Size(max = 64) String frameNumber,
    @NotNull BikeType type,
    @NotNull BikeUsage usage,
    @NotBlank String terminalId
) {}
