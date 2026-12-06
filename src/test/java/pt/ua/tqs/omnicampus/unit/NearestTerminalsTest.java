package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.TerminalAvailability;
import pt.ua.tqs.omnicampus.domain.TerminalNeed;
import pt.ua.tqs.omnicampus.dto.NearestTerminalResponse;
import pt.ua.tqs.omnicampus.dto.TerminalResponse;
import pt.ua.tqs.omnicampus.service.NearestTerminals;

/** Ordering terminals by distance and keeping those with a bike or a free dock (SCRUM-44, BR-04, BR-05). */
class NearestTerminalsTest {

    private static final double LAT = 40.6300;
    private static final double LON = -8.6590;
    /** About one meter of latitude, in degrees. */
    private static final double METER = 1 / 111_195.0;

    private static TerminalResponse terminal(String name, double metersNorth, long availableBikes, int freeDocks) {
        return new TerminalResponse(name.toLowerCase(), name, 10, freeDocks, availableBikes,
            Map.of(BikeType.E_BIKE, availableBikes), LAT + metersNorth * METER, LON, true,
            TerminalAvailability.of(availableBikes, freeDocks));
    }

    private final List<TerminalResponse> campus = List.of(
        terminal("Library", 300, 2, 0),
        terminal("Canteen", 100, 0, 4),
        terminal("Rectory", 600, 1, 3));

    private static List<String> names(List<NearestTerminalResponse> ranked) {
        return ranked.stream().map(NearestTerminalResponse::name).toList();
    }

    @Test
    @DisplayName("Without a need, every terminal is listed, the nearest first, with its distance in meters")
    void testOrderedByDistance() {
        List<NearestTerminalResponse> ranked = NearestTerminals.rank(campus, LAT, LON, null);

        assertThat(names(ranked)).containsExactly("Canteen", "Library", "Rectory");
        assertThat(ranked).extracting(NearestTerminalResponse::distanceMeters).containsExactly(100L, 300L, 600L);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @DisplayName("Asking for a bike keeps the terminals with one available; asking for a dock, those with a free dock")
    @CsvSource({"BIKE, Library;Rectory", "DOCK, Canteen;Rectory"})
    void testNeed(TerminalNeed need, String expected) {
        assertThat(names(NearestTerminals.rank(campus, LAT, LON, need))).containsExactly(expected.split(";"));
    }

    @Test
    @DisplayName("Terminals at the same distance are listed by name, so the answer is stable")
    void testTiesByName() {
        List<TerminalResponse> tied = List.of(terminal("Zoology", 200, 1, 1), terminal("Arts", 200, 1, 1));

        assertThat(names(NearestTerminals.rank(tied, LAT, LON, null))).containsExactly("Arts", "Zoology");
    }

    @Test
    @DisplayName("When no terminal has what is asked for, the answer is an empty list")
    void testNone() {
        List<TerminalResponse> full = List.of(terminal("Library", 300, 0, 0));

        assertThat(NearestTerminals.rank(full, LAT, LON, TerminalNeed.BIKE)).isEmpty();
        assertThat(NearestTerminals.rank(full, LAT, LON, TerminalNeed.DOCK)).isEmpty();
    }
}
