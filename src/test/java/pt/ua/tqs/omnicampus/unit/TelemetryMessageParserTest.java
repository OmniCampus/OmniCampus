package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import pt.ua.tqs.omnicampus.adapter.mqtt.TelemetryMessageParser;
import pt.ua.tqs.omnicampus.domain.FaultEvent;
import pt.ua.tqs.omnicampus.domain.TelemetryReading;

class TelemetryMessageParserTest {

    private static final String TOPIC = "fleet/UVS-0042/telemetry";
    private static final String DOCKED = """
        {"vehicleId":"UVS-0042","timestamp":"2026-11-26T10:00:00.593816Z","batteryPct":64,"charging":true,
         "lat":40.631,"lon":-8.6592,"terminalId":"library","locked":true}""";

    private static TelemetryReading parse(String topic, String json) {
        return TelemetryMessageParser.parse(topic, json.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("A message of the contract becomes a reading with every field")
    void testContractMessage() {
        TelemetryReading reading = parse(TOPIC, DOCKED);

        assertThat(reading.frameNumber()).isEqualTo("UVS-0042");
        assertThat(reading.timestamp()).isEqualTo(Instant.parse("2026-11-26T10:00:00.593816Z"));
        assertThat(reading.batteryPct()).isEqualTo(64);
        assertThat(reading.charging()).isTrue();
        assertThat(reading.latitude()).isEqualTo(40.631);
        assertThat(reading.longitude()).isEqualTo(-8.6592);
        assertThat(reading.terminalId()).isEqualTo("library");
        assertThat(reading.locked()).isTrue();
    }

    @Test
    @DisplayName("A riding bike has a null terminalId; fields added to the contract later are ignored")
    void testRidingAndUnknownFields() {
        TelemetryReading reading = parse(TOPIC, """
            {"vehicleId":"UVS-0042","timestamp":"2026-11-26T10:00:00Z","batteryPct":58,"charging":false,
             "lat":40.632,"lon":-8.658,"terminalId":null,"locked":false,"speedKmh":15}""");

        assertThat(reading.terminalId()).isNull();
        assertThat(reading.locked()).isFalse();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Payloads that are not JSON objects are invalid")
    @ValueSource(strings = {"{\"vehicleId\": \"UVS-0042\", \"batteryPct\": ", "not json", "[]", "null", ""})
    void testNotJson(String payload) {
        assertThatThrownBy(() -> parse(TOPIC, payload)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest(name = "without {0}")
    @DisplayName("Every field of the contract except the position and the terminal is required")
    @CsvSource({"vehicleId", "timestamp", "batteryPct", "charging", "locked"})
    void testRequiredField(String field) {
        String json = DOCKED.replaceFirst("\"" + field + "\":(\"[^\"]*\"|[^,}]*)", "\"ignored\":0");

        assertThatThrownBy(() -> parse(TOPIC, json))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining(field);
    }

    @Test
    @DisplayName("The vehicle in the payload must be the one of the topic")
    void testTopicMismatch() {
        assertThatThrownBy(() -> parse("fleet/UVS-0001/telemetry", DOCKED)).hasMessageContaining("topic");
        assertThatThrownBy(() -> parse("telemetry", DOCKED)).hasMessageContaining("topic");
    }

    @Test
    @DisplayName("The timestamp must be an ISO-8601 instant")
    void testBadTimestamp() {
        assertThatThrownBy(() -> parse(TOPIC, DOCKED.replace("2026-11-26T10:00:00.593816Z", "yesterday")))
            .hasMessageContaining("ISO-8601");
    }

    @Test
    @DisplayName("Values out of range are rejected by the reading itself")
    void testOutOfRange() {
        assertThatThrownBy(() -> parse(TOPIC, DOCKED.replace("\"batteryPct\":64", "\"batteryPct\":150")))
            .hasMessageContaining("battery");
    }

    // ---- Fault events of fleet/{vehicleId}/events (SCRUM-82)

    private static final String EVENTS = "fleet/UVS-0042/events";
    private static final String FAULT = """
        {"vehicleId":"UVS-0042","timestamp":"2026-11-26T10:00:05Z","type":"FAULT","code":"BRAKE"}""";

    private static FaultEvent parseEvent(String topic, String json) {
        return TelemetryMessageParser.parseEvent(topic, json.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("A fault event of the contract becomes the fault of the bike")
    void testFaultEvent() {
        FaultEvent event = parseEvent(EVENTS, FAULT);

        assertThat(event.frameNumber()).isEqualTo("UVS-0042");
        assertThat(event.timestamp()).isEqualTo(Instant.parse("2026-11-26T10:00:05Z"));
        assertThat(event.code()).isEqualTo("BRAKE");
    }

    @ParameterizedTest(name = "code {0}")
    @DisplayName("Every code of the contract is a fault; one the contract does not know is still NORMAL at the ticket")
    @ValueSource(strings = {"BRAKE", "LOCK", "BATTERY", "MOTOR", "GEARBOX"})
    void testKnownCodes(String code) {
        assertThat(parseEvent(EVENTS, FAULT.replace("\"BRAKE\"", "\"" + code + "\"")).code()).isEqualTo(code);
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Fault events that are not a FAULT of the bike of the topic are invalid")
    @CsvSource(delimiter = '|', textBlock = """
        {"vehicleId":"UVS-0042","timestamp":"2026-11-26T10:00:05Z","type":"ARRIVAL","code":"BRAKE"} | type
        {"vehicleId":"UVS-0001","timestamp":"2026-11-26T10:00:05Z","type":"FAULT","code":"BRAKE"}  | topic
        {"vehicleId":"UVS-0042","timestamp":"2026-11-26T10:00:05Z","type":"FAULT"}                 | code
        {"vehicleId":"UVS-0042","type":"FAULT","code":"BRAKE"}                                     | timestamp
        {"timestamp":"2026-11-26T10:00:05Z","type":"FAULT","code":"BRAKE"}                         | vehicleId
        """)
    void testInvalidFaultEvent(String json, String field) {
        assertThatThrownBy(() -> parseEvent(EVENTS, json))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining(field);
    }
}
