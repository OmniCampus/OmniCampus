package pt.ua.tqs.omnicampus.service;

import java.util.Comparator;
import java.util.List;

import pt.ua.tqs.omnicampus.domain.GeoDistance;
import pt.ua.tqs.omnicampus.domain.TerminalNeed;
import pt.ua.tqs.omnicampus.dto.NearestTerminalResponse;
import pt.ua.tqs.omnicampus.dto.TerminalResponse;

/** Ranks terminals by their distance from a point (SCRUM-44), keeping those with what the user needs. */
public final class NearestTerminals {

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
}
