package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.NearbyTerminal;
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

    @ParameterizedTest(name = "type {0}, need {1} -> {2}")
    @DisplayName("A bike type alone looks for a bike of that type; without either, every terminal is listed")
    @CsvSource(nullValues = "-", value = {"E_BIKE, -, BIKE", "E_BIKE, BIKE, BIKE", "-, DOCK, DOCK", "-, BIKE, BIKE",
        "-, -, -"})
    void testNeedFor(BikeType type, TerminalNeed need, TerminalNeed expected) {
        assertThat(NearestTerminals.needFor(type, need)).isEqualTo(expected);
    }

    @Test
    @DisplayName("A bike type with a free dock is a bad request: the type applies only to bikes")
    void testTypeWithDock() {
        assertThatThrownBy(() -> NearestTerminals.needFor(BikeType.E_BIKE, TerminalNeed.DOCK))
            .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                assertThat(e.getReason()).isEqualTo("a bike type applies only when looking for a bike");
            });
    }

    @Test
    @DisplayName("A full terminal suggests the nearest others with a free dock, never itself, at most as many as asked")
    void testWithFreeDocks() {
        List<TerminalResponse> around = List.of(terminal("Full", 0, 0, 0), terminal("Library", 300, 2, 0),
            terminal("Canteen", 100, 0, 4), terminal("Rectory", 600, 1, 3), terminal("Arts", 900, 0, 1),
            terminal("Origin", 0, 0, 2));

        List<NearbyTerminal> nearby = NearestTerminals.withFreeDocks(around, "origin", LAT, LON, 2);

        assertThat(nearby).extracting(NearbyTerminal::name).containsExactly("Canteen", "Rectory");
        assertThat(nearby.getFirst().freeDocks()).isEqualTo(4);
        assertThat(nearby.getFirst().distanceMeters()).isEqualTo(100L);
    }
}
