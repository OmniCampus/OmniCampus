package pt.ua.tqs.omnicampus.adapter.mqtt;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.paho.client.mqttv3.IMqttActionListener;
import org.eclipse.paho.client.mqttv3.IMqttAsyncClient;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.IMqttToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import pt.ua.tqs.omnicampus.domain.TelemetryReading;
import pt.ua.tqs.omnicampus.service.TelemetryPort;

/**
 * The MQTT telemetry adapter (architecture proposal, D1 and 2.3): subscribes to the telemetry topic, turns each
 * message into a reading and hands it to the {@link TelemetryPort}. It is the only code that knows the broker.
 *
 * <p>It connects in the background and retries until the broker answers, so the platform starts and serves
 * requests without it; after the first connection the client reconnects on its own and the subscription is renewed
 * on every connection. No exception from one message reaches the client, which would drop the connection.
 */
public final class MqttTelemetryAdapter implements SmartLifecycle, MqttCallbackExtended {

    private static final Logger LOG = LoggerFactory.getLogger(MqttTelemetryAdapter.class);
    private static final int TELEMETRY_QOS = 0;
    private static final int CONNECTION_TIMEOUT_SECONDS = 10;

    private final TelemetryPort port;
    private final MqttTelemetryProperties properties;
    private final IMqttAsyncClient client;
    private final ScheduledExecutorService retries = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "mqtt-telemetry-connect");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean warnedUnreachable = new AtomicBoolean();
    private volatile boolean running;
    private volatile boolean subscribed;

    public MqttTelemetryAdapter(TelemetryPort port, MqttTelemetryProperties properties, IMqttAsyncClient client) {
        this.port = port;
        this.properties = properties;
        this.client = client;
        client.setCallback(this);
    }

    @Override
    public void start() {
        running = true;
        retries.execute(this::connect);
    }

    private void connect() {
        if (!running || client.isConnected()) {
            return;
        }
        MqttConnectOptions options = new MqttConnectOptions();
        options.setAutomaticReconnect(true);
        options.setCleanSession(true);
        options.setConnectionTimeout(CONNECTION_TIMEOUT_SECONDS);
        try {
            client.connect(options, null, new IMqttActionListener() {
                @Override
                public void onSuccess(IMqttToken token) {
                    warnedUnreachable.set(false);
                }

                @Override
                public void onFailure(IMqttToken token, Throwable cause) {
                    retryLater(cause);
                }
            });
        } catch (MqttException e) {
            retryLater(e);
        }
    }

    private void retryLater(Throwable cause) {
        if (warnedUnreachable.compareAndSet(false, true)) {
            LOG.warn("MQTT broker {} unreachable ({}); retrying every {}", properties.url(), cause.getMessage(),
                properties.retryInterval());
        }
        if (running && !retries.isShutdown()) {
            retries.schedule(this::connect, properties.retryInterval().toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    /** Called on the first connection and on every reconnection; a clean session has no subscription left. */
    @Override
    public void connectComplete(boolean reconnect, String serverUri) {
        LOG.info("{} to the MQTT broker {}", reconnect ? "reconnected" : "connected", serverUri);
        try {
            client.subscribe(properties.topic(), TELEMETRY_QOS, null, new IMqttActionListener() {
                @Override
                public void onSuccess(IMqttToken token) {
                    subscribed = true;
                    LOG.info("subscribed to {}", properties.topic());
                }

                @Override
                public void onFailure(IMqttToken token, Throwable cause) {
                    LOG.warn("cannot subscribe to {}: {}", properties.topic(), cause.getMessage());
                }
            });
        } catch (MqttException e) {
            LOG.warn("cannot subscribe to {}: {}", properties.topic(), e.getMessage());
        }
    }

    @Override
    public void connectionLost(Throwable cause) {
        subscribed = false;
        LOG.warn("lost the connection to the MQTT broker ({}); reconnecting", cause == null ? "no cause" : cause.getMessage());
    }

    @Override
    public void messageArrived(String topic, MqttMessage message) {
        try {
            handle(topic, message.getPayload());
        } catch (RuntimeException e) {
            // For example the database being unavailable: the reading is lost, the ingestion goes on.
            LOG.error("telemetry message on {} could not be processed", topic, e);
        }
    }

    /** Parses one message and hands it to the port; a message that is not a valid reading is counted as invalid. */
    public void handle(String topic, byte[] payload) {
        TelemetryReading reading;
        try {
            reading = TelemetryMessageParser.parse(topic, payload);
        } catch (IllegalArgumentException e) {
            port.rejectInvalid(e.getMessage());
            return;
        }
        port.accept(reading);
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) {
        // The platform only subscribes; it publishes nothing.
    }

    public boolean isSubscribed() {
        return subscribed;
    }

    @Override
    public void stop() {
        running = false;
        subscribed = false;
        retries.shutdownNow();
        try {
            if (client.isConnected()) {
                client.disconnect().waitForCompletion(TimeUnit.SECONDS.toMillis(2));
            }
            client.close();
        } catch (MqttException e) {
            LOG.debug("error closing the MQTT client: {}", e.getMessage());
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
