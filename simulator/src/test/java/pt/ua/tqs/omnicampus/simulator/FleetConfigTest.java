package pt.ua.tqs.omnicampus.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FleetConfigTest {

    private static final TerminalSpec LIBRARY = new TerminalSpec("library", "Library", 40.631, -8.659, 8, false);

    @Test
    @DisplayName("The bundled fleet has the five campus terminals and 20 bikes")
    void testDefaultFleet() {
        FleetConfig fleet = FleetConfig.defaultFleet();

        assertThat(fleet.terminals()).extracting(TerminalSpec::name)
            .containsExactly("Library", "Engineering", "Rectory", "Residences", "Sports Hall");
        assertThat(fleet.bikeIds()).hasSize(20).startsWith("UVS-0001", "UVS-0002").endsWith("UVS-0020");
        assertThat(fleet.terminals()).noneMatch(TerminalSpec::faultyCharger);
    }

    @Test
    @DisplayName("The number of bikes can be changed, keeping the terminals")
    void testWithBikes() {
        FleetConfig fleet = FleetConfig.defaultFleet().withBikes(100);

        assertThat(fleet.bikeIds()).hasSize(100).endsWith("UVS-0100");
        assertThat(fleet.terminals()).hasSize(5);
    }

    @Test
    @DisplayName("A fleet file can mark a terminal whose charger does not work")
    void testLoadFromFile(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("fleet.json");
        Files.writeString(file, """
            {"bikePrefix": "T-", "bikes": 2, "terminals": [
              {"id": "a", "name": "A", "latitude": 40.0, "longitude": -8.0, "docks": 2, "faultyCharger": true}]}
            """);

        FleetConfig fleet = FleetConfig.load(file);

        assertThat(fleet.bikeIds()).containsExactly("T-0001", "T-0002");
        assertThat(fleet.terminals()).singleElement().extracting(TerminalSpec::faultyCharger).isEqualTo(true);
    }

    @Test
    @DisplayName("A missing fleet file is reported with its path")
    void testMissingFile(@TempDir Path dir) {
        Path missing = dir.resolve("missing.json");

        assertThatThrownBy(() -> FleetConfig.load(missing))
            .isInstanceOf(UncheckedIOException.class)
            .hasMessageContaining("missing.json");
    }

    @Test
    @DisplayName("A fleet file that is not valid JSON is rejected")
    void testInvalidJson() {
        var in = new ByteArrayInputStream("{\"bikes\": ".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> FleetConfig.parse(in))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageStartingWith("invalid fleet file");
    }

    @Test
    @DisplayName("A fleet needs a bike prefix, a non-negative number of bikes and unique terminals")
    void testValidation() {
        List<TerminalSpec> terminals = List.of(LIBRARY);

        assertThatThrownBy(() -> new FleetConfig(" ", 1, terminals)).hasMessageContaining("bikePrefix");
        assertThatThrownBy(() -> new FleetConfig("UVS-", -1, terminals)).hasMessageContaining("negative");
        assertThatThrownBy(() -> new FleetConfig("UVS-", 1, List.of())).hasMessageContaining("at least one terminal");
        assertThatThrownBy(() -> new FleetConfig("UVS-", 1, List.of(LIBRARY, LIBRARY))).hasMessageContaining("duplicate");
    }

    @Test
    @DisplayName("A terminal needs an id and at least one dock")
    void testTerminalValidation() {
        assertThatThrownBy(() -> new TerminalSpec("", "A", 0, 0, 1, false)).hasMessageContaining("id");
        assertThatThrownBy(() -> new TerminalSpec(null, "A", 0, 0, 1, false)).hasMessageContaining("id");
        assertThatThrownBy(() -> new TerminalSpec("a", "A", 0, 0, 0, false)).hasMessageContaining("dock");
    }

    @ParameterizedTest(name = "without {0}")
    @CsvSource({"bikes", "latitude", "longitude", "docks"})
    @DisplayName("A fleet file without a required number is rejected with its name, not loaded as zero")
    void testMissingNumber(String field) {
        String complete = """
            {"bikePrefix": "T-", "bikes": 2, "terminals": [
              {"id": "a", "name": "A", "latitude": 40.0, "longitude": -8.0, "docks": 2}]}
            """;
        String incomplete = complete.replaceFirst("\"" + field + "\": [-0-9.]+,? ?", "").replace(", }", "}");
        var in = new ByteArrayInputStream(incomplete.getBytes(StandardCharsets.UTF_8));

        assertThat(incomplete).isNotEqualTo(complete);
        assertThatThrownBy(() -> FleetConfig.parse(in))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageStartingWith("invalid fleet file")
            .hasMessageContaining(field);
    }

    @Test
    @DisplayName("A terminal of the fleet file that does not mention its charger has a working one")
    void testChargerWorksByDefault() {
        var in = new ByteArrayInputStream("""
            {"bikePrefix": "T-", "bikes": 2, "terminals": [
              {"id": "a", "name": "A", "latitude": 40.0, "longitude": -8.0, "docks": 2}]}
            """.getBytes(StandardCharsets.UTF_8));

        assertThat(FleetConfig.parse(in).terminals()).singleElement()
            .extracting(TerminalSpec::faultyCharger).isEqualTo(false);
    }
}
