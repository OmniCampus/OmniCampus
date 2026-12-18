package pt.ua.tqs.omnicampus.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SimulatorConfigTest {

    @Test
    @DisplayName("Without environment variables the simulator uses the local broker, 5 s and the bundled fleet")
    void testDefaults() {
        SimulatorConfig config = SimulatorConfig.fromEnvironment(Map.of());

        assertThat(config.mqttUrl()).isEqualTo("tcp://localhost:1883");
        assertThat(config.clientId()).isEqualTo("omnicampus-simulator");
        assertThat(config.topicPrefix()).isEqualTo("fleet");
        assertThat(config.publishPeriod()).isEqualTo(Duration.ofSeconds(5));
        assertThat(config.timeScale()).isEqualTo(1.0);
        assertThat(config.fleet().bikes()).isEqualTo(20);
        assertThat(config.settings()).isEqualTo(SimulationSettings.defaults());
        assertThat(config.seed()).isNull();
    }

    @Test
    @DisplayName("Every setting can be overridden from the environment")
    void testOverrides(@TempDir Path dir) throws IOException {
        Path fleetFile = dir.resolve("fleet.json");
        Files.writeString(fleetFile, """
            {"bikePrefix": "X-", "bikes": 3, "terminals": [
              {"id": "a", "name": "A", "latitude": 40.0, "longitude": -8.0, "docks": 5}]}
            """);

        SimulatorConfig config = SimulatorConfig.fromEnvironment(Map.of(
            "MQTT_URL", "tcp://mqtt:1883",
            "MQTT_CLIENT_ID", "sim-2",
            "TOPIC_PREFIX", "uvs",
            "PUBLISH_PERIOD_MS", "1000",
            "TIME_SCALE", "60",
            "FLEET_FILE", fleetFile.toString(),
            "FLEET_SIZE", " 100 ",
            "DEPARTURES_PER_HOUR", "2.5",
            "FAULTS_PER_HOUR", "0",
            "SEED", "42"));

        assertThat(config.mqttUrl()).isEqualTo("tcp://mqtt:1883");
        assertThat(config.clientId()).isEqualTo("sim-2");
        assertThat(config.topicPrefix()).isEqualTo("uvs");
        assertThat(config.publishPeriod()).isEqualTo(Duration.ofSeconds(1));
        assertThat(config.timeScale()).isEqualTo(60.0);
        assertThat(config.fleet().bikeIds()).hasSize(100).startsWith("X-0001");
        assertThat(config.settings().departuresPerHour()).isEqualTo(2.5);
        assertThat(config.settings().faultsPerHour()).isZero();
        assertThat(config.seed()).isEqualTo(42L);
    }

    @Test
    @DisplayName("A value that is not a number is reported with the variable name")
    void testInvalidNumber() {
        Map<String, String> env = Map.of("FLEET_SIZE", "twenty");

        assertThatThrownBy(() -> SimulatorConfig.fromEnvironment(env))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("FLEET_SIZE must be a number, got \"twenty\"");
    }

    @Test
    @DisplayName("Negative rates are rejected")
    void testNegativeRate() {
        Map<String, String> env = Map.of("FAULTS_PER_HOUR", "-1");

        assertThatThrownBy(() -> SimulatorConfig.fromEnvironment(env))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("faultsPerHour");
    }

    @Test
    @DisplayName("A variable that is set but blank counts as missing, as Docker Compose sends a key without a value")
    void testBlankVariables() {
        SimulatorConfig config = SimulatorConfig.fromEnvironment(Map.of(
            "MQTT_URL", "", "FLEET_FILE", "", "FLEET_SIZE", " ", "PUBLISH_PERIOD_MS", "", "SEED", ""));

        assertThat(config).isEqualTo(SimulatorConfig.fromEnvironment(Map.of()));
    }
}
