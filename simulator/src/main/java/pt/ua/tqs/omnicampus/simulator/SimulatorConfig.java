package pt.ua.tqs.omnicampus.simulator;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Configuration of the simulator container, read from environment variables (all optional; a blank one counts as
 * missing, because Docker Compose sends a key without a value as an empty string):
 *
 * <ul>
 *   <li>{@code MQTT_URL} broker, default {@code tcp://localhost:1883}; {@code MQTT_CLIENT_ID}, default
 *       {@code omnicampus-simulator}; {@code TOPIC_PREFIX}, default {@code fleet}</li>
 *   <li>{@code PUBLISH_PERIOD_MS} how often every bike sends its telemetry, default 5000</li>
 *   <li>{@code TIME_SCALE} simulated seconds per real second, default 1, at most 3600 (60 makes a real minute an hour)</li>
 *   <li>{@code FLEET_FILE} a fleet JSON file instead of the bundled one; {@code FLEET_SIZE} number of bikes</li>
 *   <li>{@code DEPARTURES_PER_HOUR}, {@code FAULTS_PER_HOUR} rates per bike; {@code SEED} for a repeatable run</li>
 * </ul>
 */
public record SimulatorConfig(String mqttUrl, String clientId, String topicPrefix, Duration publishPeriod,
                              double timeScale, FleetConfig fleet, SimulationSettings settings, Long seed) {

    public static SimulatorConfig fromEnvironment(Map<String, String> environment) {
        Map<String, String> env = environment.entrySet().stream()
            .filter(variable -> !variable.getValue().isBlank())
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        FleetConfig fleet = env.containsKey("FLEET_FILE")
            ? FleetConfig.load(Path.of(env.get("FLEET_FILE")))
            : FleetConfig.defaultFleet();
        if (env.containsKey("FLEET_SIZE")) {
            fleet = fleet.withBikes(parse(env, "FLEET_SIZE", Integer::parseInt));
        }
        SimulationSettings settings = SimulationSettings.defaults();
        if (env.containsKey("DEPARTURES_PER_HOUR")) {
            settings = settings.withDeparturesPerHour(parse(env, "DEPARTURES_PER_HOUR", Double::parseDouble));
        }
        if (env.containsKey("FAULTS_PER_HOUR")) {
            settings = settings.withFaultsPerHour(parse(env, "FAULTS_PER_HOUR", Double::parseDouble));
        }
        return new SimulatorConfig(
            env.getOrDefault("MQTT_URL", "tcp://localhost:1883"),
            env.getOrDefault("MQTT_CLIENT_ID", "omnicampus-simulator"),
            env.getOrDefault("TOPIC_PREFIX", "fleet"),
            Duration.ofMillis(env.containsKey("PUBLISH_PERIOD_MS") ? parse(env, "PUBLISH_PERIOD_MS", Long::parseLong) : 5000),
            env.containsKey("TIME_SCALE") ? parse(env, "TIME_SCALE", Double::parseDouble) : 1.0,
            fleet,
            settings,
            env.containsKey("SEED") ? parse(env, "SEED", Long::parseLong) : null);
    }

    private static <T> T parse(Map<String, String> env, String name, Function<String, T> parser) {
        String value = env.get(name);
        try {
            return parser.apply(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " must be a number, got \"" + value + "\"", e);
        }
    }
}
