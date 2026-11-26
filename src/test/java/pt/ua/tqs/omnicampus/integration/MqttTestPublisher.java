package pt.ua.tqs.omnicampus.integration;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

/** Plays the fleet simulator in tests: publishes raw payloads to the shared broker. */
public final class MqttTestPublisher implements AutoCloseable {

    private final MqttClient client;

    public MqttTestPublisher(String brokerUrl) {
        try {
            client = new MqttClient(brokerUrl, "test-publisher-" + UUID.randomUUID(), new MemoryPersistence());
            client.connect();
        } catch (MqttException e) {
            throw new IllegalStateException("cannot connect to the test broker " + brokerUrl, e);
        }
    }

    /** Publishes with QoS 1, so the broker has the message when this returns. */
    public void publish(String topic, String payload) {
        try {
            client.publish(topic, payload.getBytes(StandardCharsets.UTF_8), 1, false);
        } catch (MqttException e) {
            throw new IllegalStateException("cannot publish to " + topic, e);
        }
    }

    @Override
    public void close() throws MqttException {
        if (client.isConnected()) {
            client.disconnect();
        }
        client.close();
    }
}
