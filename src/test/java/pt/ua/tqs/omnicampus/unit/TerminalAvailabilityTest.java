package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.domain.TerminalAvailability;

/**
 * US-02: a terminal with no available bike is empty, one with no free dock is full, the rest are available. The
 * map derives this once, on the server, so the page cannot disagree with the API.
 */
class TerminalAvailabilityTest {

    @ParameterizedTest(name = "{0} bikes and {1} free docks is {2}")
    @CsvSource({
        // available bikes, free docks, expected
        "3, 2, AVAILABLE",
        "0, 12, EMPTY",
        "12, 0, FULL",
        // Boundary: no available bike and no free dock (a terminal with 0 docks included) is full first: nobody can
        // dock a bike there, whatever is in the docks.
        "0, 0, FULL",
        // Boundary: one free dock and one available bike, which is still usable.
        "1, 1, AVAILABLE",
        // More bikes than docks reads a negative free dock and is still full: nobody can return a bike there.
        "3, -1, FULL",
    })
    @DisplayName("Occupancy follows the available bikes and the free docks")
    void testAvailability(long availableBikes, int freeDocks, TerminalAvailability expected) {
        assertThat(TerminalAvailability.of(availableBikes, freeDocks)).isEqualTo(expected);
    }

    @Test
    @DisplayName("A terminal with no available bike is empty even when it has free docks")
    void testEmptinessWinsOverFreeDocks() {
        assertThat(TerminalAvailability.of(0, 11)).isEqualTo(TerminalAvailability.EMPTY);
    }
}
