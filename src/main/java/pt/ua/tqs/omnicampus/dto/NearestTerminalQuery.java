package pt.ua.tqs.omnicampus.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.Coordinates;
import pt.ua.tqs.omnicampus.domain.TerminalNeed;

/**
 * Where the user looks for the nearest terminals from (SCRUM-44): their location, or a terminal they choose when they
 * do not share it, what they need there, and how many terminals to list. The bounds also refuse NaN and the
 * infinities. {@code from} is at most as long as a terminal id (64 characters in the database).
 */
public record NearestTerminalQuery(
    @DecimalMin(Coordinates.MIN_LATITUDE) @DecimalMax(Coordinates.MAX_LATITUDE) Double latitude,
    @DecimalMin(Coordinates.MIN_LONGITUDE) @DecimalMax(Coordinates.MAX_LONGITUDE) Double longitude,
    @Size(max = 64) String from,
    BikeType type,
    TerminalNeed need,
    @Min(1) @Max(NearestTerminalQuery.MAX_LIMIT) Integer limit
) {

    /** The terminals listed when the request does not say: a page of the nearest, the collection is never unbounded. */
    public static final int DEFAULT_LIMIT = 10;

    /** The most terminals one request lists. */
    public static final int MAX_LIMIT = 50;

    public int limitOrDefault() {
        return limit == null ? DEFAULT_LIMIT : limit;
    }
}
