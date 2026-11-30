package pt.ua.tqs.omnicampus.simulator;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Test subscriber: plays the platform's side of the contract and keeps every message it receives. */
public final class MqttProbe implements AutoCloseable {

    /** A message as the platform would see it: the topic and the parsed JSON payload. */
    public record Received(String topic, JsonNode payload) {
    }

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final MqttClient client;
    private final List<Received> received = new CopyOnWriteArrayList<>();

    public MqttProbe(String brokerUrl, String... topicFilters) throws MqttException {
        client = new MqttClient(brokerUrl, "probe-" + UUID.randomUUID(), new MemoryPersistence());
        MqttConnectOptions options = new MqttConnectOptions();
        options.setCleanSession(true);
        client.connect(options);
        for (String filter : topicFilters) {
            client.subscribe(filter, 1, (topic, message) -> received.add(new Received(topic, MAPPER.readTree(message.getPayload()))));
        }
    }

    public List<Received> received() {
        return received;
    }

    public List<Received> on(Predicate<String> topic) {
        return received.stream().filter(r -> topic.test(r.topic())).toList();
    }

    /** Waits until a received message matches, or the timeout passes; returns whether one did. */
    public boolean awaitMessage(Predicate<Received> condition, Duration timeout) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (received.stream().anyMatch(condition)) {
                return true;
            }
            Thread.sleep(50);
        }
        return received.stream().anyMatch(condition);
    }

    @Override
    public void close() throws MqttException {
        if (client.isConnected()) {
            client.disconnect();
        }
        client.close();
    }
}
