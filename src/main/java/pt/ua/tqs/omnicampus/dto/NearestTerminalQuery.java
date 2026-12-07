package pt.ua.tqs.omnicampus.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.Coordinates;
import pt.ua.tqs.omnicampus.domain.TerminalNeed;

/**
 * Where the user looks for the nearest terminals from (SCRUM-44): their location, or a terminal they choose when they
 * do not share it, and what they need there. The bounds also refuse NaN and the infinities.
 */
public record NearestTerminalQuery(
    @DecimalMin(Coordinates.MIN_LATITUDE) @DecimalMax(Coordinates.MAX_LATITUDE) Double latitude,
    @DecimalMin(Coordinates.MIN_LONGITUDE) @DecimalMax(Coordinates.MAX_LONGITUDE) Double longitude,
    @Size(max = 64) String from,
    BikeType type,
    TerminalNeed need
) {}
