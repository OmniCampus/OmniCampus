package pt.ua.tqs.omnicampus.simulator;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/** One Eclipse Mosquitto container shared by the tests of a run, as in docker-compose.yml. */
public final class MosquittoBroker {

    private static final int MQTT_PORT = 1883;
    private static GenericContainer<?> container;

    private MosquittoBroker() {
    }

    public static synchronized String url() {
        if (container == null) {
            container = new GenericContainer<>(DockerImageName.parse("eclipse-mosquitto:2"))
                .withCommand("mosquitto", "-c", "/mosquitto-no-auth.conf")
                .withExposedPorts(MQTT_PORT)
                .waitingFor(Wait.forListeningPort());
            container.start();
        }
        return "tcp://" + container.getHost() + ":" + container.getMappedPort(MQTT_PORT);
    }
}
