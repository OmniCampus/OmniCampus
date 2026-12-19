package pt.ua.tqs.omnicampus.simulator;

import java.lang.System.Logger.Level;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

import tools.jackson.databind.json.JsonMapper;

/**
 * Publishes to the topics of the integration contract (architecture proposal, 2.3): telemetry on
 * {@code {prefix}/{vehicleId}/telemetry} with QoS 0, fault events on {@code {prefix}/{vehicleId}/events} with QoS 1.
 * Messages are not retained. While the broker is down or does not confirm, messages are dropped and the simulation
 * goes on.
 */
public final class MqttTelemetryPublisher implements TelemetryPublisher {

    private static final System.Logger LOG = System.getLogger(MqttTelemetryPublisher.class.getName());
    private static final int TELEMETRY_QOS = 0;
    private static final int EVENT_QOS = 1;
    private static final int CONNECTION_TIMEOUT_SECONDS = 10;
    /** How long a call waits for the broker. Paho waits forever by default, which would stop the simulation thread. */
    private static final Duration ANSWER_TIMEOUT = Duration.ofSeconds(5);
    /** How long closing waits for messages not confirmed yet. Paho's 30 seconds are more than Docker gives to stop. */
    private static final Duration CLOSE_TIMEOUT = Duration.ofSeconds(2);

    private final MqttClient client;
    private final String topicPrefix;
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final AtomicBoolean dropping = new AtomicBoolean();

    public MqttTelemetryPublisher(String brokerUrl, String clientId, String topicPrefix) {
        try {
            this.client = new MqttClient(brokerUrl, clientId, new MemoryPersistence());
        } catch (MqttException e) {
            throw new IllegalArgumentException("invalid MQTT broker URL " + brokerUrl, e);
        }
        client.setTimeToWait(ANSWER_TIMEOUT.toMillis());
        this.topicPrefix = topicPrefix;
    }

    /** Connects to the broker, retrying until it is reachable; after that, Paho reconnects on its own. */
    public void connect(Duration retryEvery) throws InterruptedException {
        MqttConnectOptions options = new MqttConnectOptions();
        options.setAutomaticReconnect(true);
        options.setCleanSession(true);
        options.setConnectionTimeout(CONNECTION_TIMEOUT_SECONDS);
        while (!client.isConnected()) {
            try {
                client.connect(options);
                LOG.log(Level.INFO, "connected to the MQTT broker {0}", client.getServerURI());
            } catch (MqttException e) {
                LOG.log(Level.WARNING, "MQTT broker {0} not reachable ({1}), retrying in {2}",
                    client.getServerURI(), e.getMessage(), retryEvery);
                Thread.sleep(retryEvery.toMillis());
            }
        }
    }

    public boolean isConnected() {
        return client.isConnected();
    }

    @Override
    public void publishTelemetry(TelemetryMessage message) {
        publish(topicPrefix + "/" + message.vehicleId() + "/telemetry", message, TELEMETRY_QOS);
    }

    @Override
    public void publishEvent(FaultEvent event) {
        if (!publish(topicPrefix + "/" + event.vehicleId() + "/events", event, EVENT_QOS)) {
            // Unlike telemetry, a fault is not repeated in the next period, so each one that may be lost is logged.
            LOG.log(Level.WARNING, "fault {0} of bike {1} was not confirmed by the broker", event.code(), event.vehicleId());
        }
    }

    /** Publishes the message and returns whether the broker took it. */
    private boolean publish(String topic, Object payload, int qos) {
        try {
            client.publish(topic, mapper.writeValueAsBytes(payload), qos, false);
            if (dropping.compareAndSet(true, false)) {
                LOG.log(Level.INFO, "publishing again");
            }
            return true;
        } catch (MqttException e) {
            // Logged once per outage, not once per message.
            if (dropping.compareAndSet(false, true)) {
                LOG.log(Level.WARNING, "cannot publish ({0}); dropping messages until the broker is back", e.getMessage());
            }
            return false;
        }
    }

    @Override
    public void close() {
        try {
            if (client.isConnected()) {
                client.disconnect(CLOSE_TIMEOUT.toMillis());
            }
            client.close();
        } catch (MqttException e) {
            LOG.log(Level.WARNING, "error closing the MQTT client: {0}", e.getMessage());
        }
    }
}
