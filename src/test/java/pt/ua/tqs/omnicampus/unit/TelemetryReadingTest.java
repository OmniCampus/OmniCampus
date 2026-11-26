package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import pt.ua.tqs.omnicampus.domain.TelemetryReading;

class TelemetryReadingTest {

    private static final Instant AT = Instant.parse("2026-11-26T10:00:00Z");

    private static TelemetryReading reading(int battery, Double lat, Double lon, String terminalId) {
        return new TelemetryReading("UVS-0042", AT, battery, true, lat, lon, terminalId, true);
    }

    @ParameterizedTest(name = "battery {0} %")
    @DisplayName("Battery from 0 % to 100 % is accepted (BR-32)")
    @ValueSource(ints = {0, 1, 64, 99, 100})
    void testBatteryInRange(int battery) {
        assertThat(reading(battery, 40.63, -8.65, "t-1").batteryPct()).isEqualTo(battery);
    }

    @ParameterizedTest(name = "battery {0} %")
    @DisplayName("Battery below 0 % or above 100 % makes the reading invalid (BR-32)")
    @ValueSource(ints = {-1, 101, 150})
    void testBatteryOutOfRange(int battery) {
        assertThatThrownBy(() -> reading(battery, 40.63, -8.65, "t-1"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("battery");
    }

    @ParameterizedTest(name = "({0}, {1}) valid={2}")
    @DisplayName("Coordinates must be on the globe")
    @CsvSource({
        "90, 180, true", "-90, -180, true", "0, 0, true",
        "90.0001, 0, false", "-90.0001, 0, false", "0, 180.0001, false", "0, -180.0001, false"
    })
    void testCoordinates(double lat, double lon, boolean valid) {
        if (valid) {
            assertThat(reading(50, lat, lon, null).latitude()).isEqualTo(lat);
        } else {
            assertThatThrownBy(() -> reading(50, lat, lon, null)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    @DisplayName("A riding bike needs a position, and a docked bike may come without one")
    void testTerminalOrPosition() {
        assertThat(reading(50, null, null, "t-1").terminalId()).isEqualTo("t-1");
        assertThat(reading(50, 40.63, -8.65, null).terminalId()).isNull();
        assertThatThrownBy(() -> reading(50, null, null, null)).hasMessageContaining("terminal or a position");
        assertThatThrownBy(() -> reading(50, 40.63, null, "t-1")).hasMessageContaining("together");
    }

    @Test
    @DisplayName("A blank terminal id means the bike is away from a terminal")
    void testBlankTerminal() {
        assertThat(reading(50, 40.63, -8.65, " ").terminalId()).isNull();
    }

    @Test
    @DisplayName("A reading needs the bike and the time")
    void testRequiredFields() {
        assertThatThrownBy(() -> new TelemetryReading(" ", AT, 50, true, 40.6, -8.6, null, true))
            .hasMessageContaining("bike");
        assertThatThrownBy(() -> new TelemetryReading("UVS-0042", null, 50, true, 40.6, -8.6, null, true))
            .hasMessageContaining("timestamp");
    }
}
