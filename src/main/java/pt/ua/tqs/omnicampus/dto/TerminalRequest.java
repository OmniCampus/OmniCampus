package pt.ua.tqs.omnicampus.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import pt.ua.tqs.omnicampus.domain.Coordinates;

public record TerminalRequest(
    @NotBlank @Size(max = 255) String name,
    @NotNull @Min(1) Integer docks,
    @NotNull @DecimalMin(Coordinates.MIN_LATITUDE) @DecimalMax(Coordinates.MAX_LATITUDE) Double latitude,
    @NotNull @DecimalMin(Coordinates.MIN_LONGITUDE) @DecimalMax(Coordinates.MAX_LONGITUDE) Double longitude
) {}
