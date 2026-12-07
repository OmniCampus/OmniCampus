package pt.ua.tqs.omnicampus.service;

import java.util.Comparator;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.GeoDistance;
import pt.ua.tqs.omnicampus.domain.NearbyTerminal;
import pt.ua.tqs.omnicampus.domain.TerminalNeed;
import pt.ua.tqs.omnicampus.dto.NearestTerminalResponse;
import pt.ua.tqs.omnicampus.dto.TerminalResponse;

/**
 * Ranks terminals by their distance from a point, keeping those with what the user needs: the nearest terminals
 * (SCRUM-44) and the terminals offered when a terminal is full (SCRUM-47) follow this one rule.
 */
public final class NearestTerminals {

    public static final String TYPE_ONLY_FOR_BIKES = "a bike type applies only when looking for a bike";

    private NearestTerminals() {
    }

    /**
     * The terminals with an available bike ({@link TerminalNeed#BIKE}, BR-04), with a free dock ({@link
     * TerminalNeed#DOCK}, BR-05) or all of them ({@code need} null), the nearest first and ties by name.
     */
    public static List<NearestTerminalResponse> rank(List<TerminalResponse> terminals, double latitude,
                                                     double longitude, TerminalNeed need) {
        return terminals.stream()
            .filter(t -> need == null || need == TerminalNeed.BIKE && t.availableBikes() > 0
                || need == TerminalNeed.DOCK && t.freeDocks() > 0)
            .map(t -> NearestTerminalResponse.of(t,
                Math.round(GeoDistance.meters(latitude, longitude, t.latitude(), t.longitude()))))
            .sorted(Comparator.comparingLong(NearestTerminalResponse::distanceMeters)
                .thenComparing(NearestTerminalResponse::name))
            .toList();
    }

    /** What the user looks for: a bike type alone means a bike of that type (BR-04); it never applies to a dock. */
    public static TerminalNeed needFor(BikeType type, TerminalNeed need) {
        if (type == null) {
            return need;
        }
        if (need == TerminalNeed.DOCK) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, TYPE_ONLY_FOR_BIKES);
        }
        return TerminalNeed.BIKE;
    }

    /** The {@code limit} terminals with a free dock nearest to terminal {@code fromId}, which is left out (BR-05). */
    public static List<NearbyTerminal> withFreeDocks(List<TerminalResponse> terminals, String fromId, double latitude,
                                                     double longitude, int limit) {
        return rank(terminals, latitude, longitude, TerminalNeed.DOCK).stream()
            .filter(t -> !t.id().equals(fromId))
            .limit(limit)
            .map(t -> new NearbyTerminal(t.id(), t.name(), t.freeDocks(), t.distanceMeters()))
            .toList();
    }
}
