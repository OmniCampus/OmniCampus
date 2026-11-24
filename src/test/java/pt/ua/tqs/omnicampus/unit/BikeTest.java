package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.Terminal;

class BikeTest {

    private final Terminal library = new Terminal("t-1", "Library", 12, 40.63, -8.65);

    @Test
    @DisplayName("A new bike starts in MAINTENANCE at its terminal (BR-26)")
    void testNewBikeStartsInMaintenance() {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.SHORT, library);

        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);
        assertThat(bike.getTerminal()).isSameAs(library);
        assertThat(bike.getFrameNumber()).isEqualTo("UVS-0042");
        assertThat(bike.getType()).isEqualTo(BikeType.E_BIKE);
        assertThat(bike.getUsage()).isEqualTo(BikeUsage.SHORT);
    }

    @ParameterizedTest(name = "\"{0}\" -> \"{1}\"")
    @DisplayName("Frame numbers are trimmed and upper-cased, so case does not make them distinct")
    @CsvSource(delimiter = '|', value = {
        "UVS-0042|UVS-0042",
        "uvs-0042|UVS-0042",
        "'  Uvs-0042 '|UVS-0042"
    })
    void testFrameNumberIsNormalised(String raw, String expected) {
        assertThat(Bike.normaliseFrameNumber(raw)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}, {1} -> offered={2}")
    @DisplayName("Only an AVAILABLE bike of the short-reservation pool is offered for short use (BR-04)")
    @CsvSource({
        "AVAILABLE, SHORT, true",
        "AVAILABLE, PLAN, false",
        "RESERVED, SHORT, false",
        "IN_USE, SHORT, false",
        "MAINTENANCE, SHORT, false",
        "RETIRED, SHORT, false",
        "RESERVED, PLAN, false",
        "MAINTENANCE, PLAN, false"
    })
    void testAvailableForShortUse(BikeState state, BikeUsage usage, boolean offered) {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, usage, library);
        // The lifecycle commands that change the state are SCRUM-72.
        ReflectionTestUtils.setField(bike, "state", state);

        assertThat(bike.isAvailableForShortUse()).isEqualTo(offered);
    }
}
