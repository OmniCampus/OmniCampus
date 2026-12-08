package pt.ua.tqs.omnicampus.adapter.mqtt;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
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
import org.eclipse.paho.client.mqttv3.MqttTopic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.dao.DataIntegrityViolationException;

import pt.ua.tqs.omnicampus.domain.FaultEvent;
import pt.ua.tqs.omnicampus.domain.TelemetryReading;
import pt.ua.tqs.omnicampus.service.TelemetryPort;

/**
 * The MQTT telemetry adapter (architecture proposal, D1 and 2.3): subscribes to the telemetry and the fault-event
 * topics of the fleet, turns each message into a reading or a fault and hands it to the {@link TelemetryPort}. It is
 * the only code that knows the broker.
 *
 * <p>It connects in the background and retries until the broker answers, so the platform starts and serves
 * requests without it; after the first connection the client reconnects on its own and the subscriptions are renewed
 * on every connection. No exception from one message reaches the client, which would drop the connection.
 */
public final class MqttTelemetryAdapter implements SmartLifecycle, MqttCallbackExtended {

    private static final Logger LOG = LoggerFactory.getLogger(MqttTelemetryAdapter.class);
    private static final int TELEMETRY_QOS = 0;
    private static final int EVENT_QOS = 1;
    private static final String DUPLICATE_FAULT_CONSTRAINT = "uq_tickets_open_fault";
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
    private final Set<String> subscribed = ConcurrentHashMap.newKeySet();
    private volatile boolean running;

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
        subscribe(properties.topic(), TELEMETRY_QOS);
        subscribe(properties.eventsTopic(), EVENT_QOS);
    }

    private void subscribe(String filter, int qos) {
        try {
            client.subscribe(filter, qos, null, new IMqttActionListener() {
                @Override
                public void onSuccess(IMqttToken token) {
                    subscribed.add(filter);
                    LOG.info("subscribed to {}", filter);
                }

                @Override
                public void onFailure(IMqttToken token, Throwable cause) {
                    LOG.warn("cannot subscribe to {}: {}", filter, cause.getMessage());
                }
            });
        } catch (MqttException e) {
            LOG.warn("cannot subscribe to {}: {}", filter, e.getMessage());
        }
    }

    @Override
    public void connectionLost(Throwable cause) {
        subscribed.clear();
        LOG.warn("lost the connection to the MQTT broker ({}); reconnecting", cause == null ? "no cause" : cause.getMessage());
    }

    @Override
    public void messageArrived(String topic, MqttMessage message) {
        try {
            handle(topic, message.getPayload());
        } catch (RuntimeException e) {
            if (isDuplicateFault(e)) {
                // Another fault event of the same bike and code won the race: the unique index refused this
                // second ticket, so the message is a duplicate and nothing was lost.
                LOG.info("duplicate fault event on {} dropped", topic);
            } else {
                // For example the database being unavailable: the reading is lost, the ingestion goes on.
                LOG.error("telemetry message on {} could not be processed", topic, e);
            }
        }
    }

    /** The ticket index is the only unique constraint a fault event can break (SCRUM-82). */
    private static boolean isDuplicateFault(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof DataIntegrityViolationException && cause.getMessage() != null
                && cause.getMessage().contains(DUPLICATE_FAULT_CONSTRAINT)) {
                return true;
            }
        }
        return false;
    }

    /** Parses one message and hands it to the port; a message that is not valid is counted as invalid. */
    public void handle(String topic, byte[] payload) {
        try {
            if (MqttTopic.isMatched(properties.eventsTopic(), topic)) {
                FaultEvent fault = TelemetryMessageParser.parseEvent(topic, payload);
                port.acceptFault(fault);
            } else {
                TelemetryReading reading = TelemetryMessageParser.parse(topic, payload);
                port.accept(reading);
            }
        } catch (IllegalArgumentException e) {
            port.rejectInvalid(e.getMessage());
        }
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) {
        // The platform only subscribes; it publishes nothing.
    }

    /** Whether both subscriptions, telemetry and fault events, are in place. */
    public boolean isSubscribed() {
        return subscribed.size() == 2;
    }

    @Override
    public void stop() {
        running = false;
        subscribed.clear();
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
