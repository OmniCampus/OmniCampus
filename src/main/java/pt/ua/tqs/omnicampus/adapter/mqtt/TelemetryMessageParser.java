package pt.ua.tqs.omnicampus.adapter.mqtt;

import java.time.Instant;
import java.time.format.DateTimeParseException;

import pt.ua.tqs.omnicampus.domain.TelemetryReading;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Turns a message of {@code fleet/{vehicleId}/telemetry} into a reading (architecture proposal, 2.3). This and
 * {@link MqttTelemetryAdapter} are the only code that knows the message format.
 */
public final class TelemetryMessageParser {

    /** The JSON payload as sent; boxed types, so a missing field is detected instead of read as 0 or false. */
    private record Payload(String vehicleId, String timestamp, Integer batteryPct, Boolean charging,
                           Double lat, Double lon, String terminalId, Boolean locked) {
    }

    // Fields added to the contract later are ignored, so the simulator can evolve first.
    private static final JsonMapper JSON = JsonMapper.builder()
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .build();

    private TelemetryMessageParser() {
    }

    /**
     * Parses one message.
     *
     * @throws IllegalArgumentException if the payload is not a valid reading for the vehicle of the topic
     */
    public static TelemetryReading parse(String topic, byte[] payload) {
        Payload message;
        try {
            message = JSON.readValue(payload, Payload.class);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("payload is not valid JSON: " + e.getOriginalMessage(), e);
        }
        if (message == null) {
            throw new IllegalArgumentException("payload is empty");
        }
        requirePresent("vehicleId", message.vehicleId());
        requirePresent("timestamp", message.timestamp());
        requirePresent("batteryPct", message.batteryPct());
        requirePresent("charging", message.charging());
        requirePresent("locked", message.locked());
        String topicVehicle = vehicleOf(topic);
        if (!message.vehicleId().equals(topicVehicle)) {
            throw new IllegalArgumentException("vehicleId does not match the topic");
        }
        Instant timestamp;
        try {
            timestamp = Instant.parse(message.timestamp());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("timestamp is not an ISO-8601 instant", e);
        }
        return new TelemetryReading(message.vehicleId(), timestamp, message.batteryPct(), message.charging(),
            message.lat(), message.lon(), message.terminalId(), message.locked());
    }

    /** The {vehicleId} level of {@code fleet/{vehicleId}/telemetry}. */
    private static String vehicleOf(String topic) {
        String[] levels = topic.split("/", -1);
        if (levels.length < 2) {
            throw new IllegalArgumentException("topic has no vehicle level");
        }
        return levels[levels.length - 2];
    }

    private static void requirePresent(String field, Object value) {
        if (value == null) {
            throw new IllegalArgumentException(field + " is missing");
        }
    }
}
