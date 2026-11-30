package pt.ua.tqs.omnicampus.integration;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/** Shared Eclipse Mosquitto broker for the telemetry tests, the same image as in docker-compose.yml. */
public final class MosquittoTestContainer {

    private static final int MQTT_PORT = 1883;
    private static final GenericContainer<?> CONTAINER;

    static {
        CONTAINER = new GenericContainer<>(DockerImageName.parse("eclipse-mosquitto:2"))
            .withCommand("mosquitto", "-c", "/mosquitto-no-auth.conf")
            .withExposedPorts(MQTT_PORT)
            .waitingFor(Wait.forListeningPort());
        CONTAINER.start();
        Runtime.getRuntime().addShutdownHook(new Thread(CONTAINER::stop));
    }

    private MosquittoTestContainer() {
    }

    public static String url() {
        return "tcp://" + CONTAINER.getHost() + ":" + CONTAINER.getMappedPort(MQTT_PORT);
    }
}
