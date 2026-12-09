package pt.ua.tqs.omnicampus.adapter.mqtt;

import java.time.Instant;
import java.time.format.DateTimeParseException;

import pt.ua.tqs.omnicampus.domain.FaultEvent;
import pt.ua.tqs.omnicampus.domain.TelemetryReading;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Turns a message of {@code fleet/{vehicleId}/telemetry} into a reading and one of {@code fleet/{vehicleId}/events}
 * into a fault (architecture proposal, 2.3, SCRUM-82). This and {@link MqttTelemetryAdapter} are the only code that
 * knows the message format.
 */
public final class TelemetryMessageParser {

    private static final String FAULT = "FAULT";

    /** The telemetry payload as sent; boxed types, so a missing field is detected instead of read as 0 or false. */
    private record Payload(String vehicleId, String timestamp, Integer batteryPct, Boolean charging,
                           Double lat, Double lon, String terminalId, Boolean locked) {
    }

    /** The fault event as sent by the fleet; the type is always {@code FAULT}. */
    private record EventPayload(String vehicleId, String timestamp, String type, String code) {
    }

    // Fields added to the contract later are ignored, so the simulator can evolve first.
    private static final JsonMapper JSON = JsonMapper.builder()
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .build();

    private TelemetryMessageParser() {
    }

    /**
     * Parses one telemetry message.
     *
     * @throws IllegalArgumentException if the payload is not a valid reading for the vehicle of the topic
     */
    public static TelemetryReading parse(String topic, byte[] payload) {
        Payload message = read(payload, Payload.class);
        requirePresent("vehicleId", message.vehicleId());
        requirePresent("timestamp", message.timestamp());
        requirePresent("batteryPct", message.batteryPct());
        requirePresent("charging", message.charging());
        requirePresent("locked", message.locked());
        String vehicle = vehicleOf(topic, message.vehicleId());
        return new TelemetryReading(vehicle, instant(message.timestamp()), message.batteryPct(), message.charging(),
            message.lat(), message.lon(), message.terminalId(), message.locked());
    }

    /**
     * Parses one fault event.
     *
     * @throws IllegalArgumentException if the payload is not a fault of the vehicle of the topic
     */
    public static FaultEvent parseEvent(String topic, byte[] payload) {
        EventPayload message = read(payload, EventPayload.class);
        requirePresent("vehicleId", message.vehicleId());
        requirePresent("timestamp", message.timestamp());
        requirePresent("type", message.type());
        requirePresent("code", message.code());
        if (!FAULT.equals(message.type())) {
            throw new IllegalArgumentException("event type " + message.type() + " is not " + FAULT);
        }
        String vehicle = vehicleOf(topic, message.vehicleId());
        return new FaultEvent(vehicle, instant(message.timestamp()), message.code());
    }

    private static <T> T read(byte[] payload, Class<T> type) {
        T message;
        try {
            message = JSON.readValue(payload, type);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("payload is not valid JSON: " + e.getOriginalMessage(), e);
        }
        if (message == null) {
            throw new IllegalArgumentException("payload is empty");
        }
        return message;
    }

    /** The {vehicleId} of {@code fleet/{vehicleId}/telemetry} and {@code fleet/{vehicleId}/events}. */
    private static String vehicleOf(String topic, String vehicleId) {
        String[] levels = topic.split("/", -1);
        if (levels.length < 2) {
            throw new IllegalArgumentException("topic has no vehicle level");
        }
        if (!levels[levels.length - 2].equals(vehicleId)) {
            throw new IllegalArgumentException("vehicleId does not match the topic");
        }
        return vehicleId;
    }

    private static Instant instant(String timestamp) {
        try {
            return Instant.parse(timestamp);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("timestamp is not an ISO-8601 instant", e);
        }
    }

    private static void requirePresent(String field, Object value) {
        if (value == null) {
            throw new IllegalArgumentException(field + " is missing");
        }
    }
}
