package pt.ua.tqs.omnicampus.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

class MqttTelemetryPublisherIT {

    private static final Duration WAIT = Duration.ofSeconds(5);

    @Test
    @DisplayName("Telemetry goes to fleet/{vehicleId}/telemetry with the fields of the contract")
    void testTelemetryContract() throws Exception {
        String url = MosquittoBroker.url();
        try (var probe = new MqttProbe(url, "fleet/+/telemetry");
             var publisher = new MqttTelemetryPublisher(url, "it-telemetry", "fleet")) {
            publisher.connect(Duration.ofMillis(200));

            publisher.publishTelemetry(new TelemetryMessage("UVS-0042", "2026-11-26T10:00:00Z", 64, true,
                40.631, -8.659, "library", true));

            assertThat(probe.awaitMessage(r -> r.topic().equals("fleet/UVS-0042/telemetry"), WAIT)).isTrue();
            JsonNode payload = probe.received().getFirst().payload();
            assertThat(payload.get("vehicleId").asString()).isEqualTo("UVS-0042");
            assertThat(payload.get("timestamp").asString()).isEqualTo("2026-11-26T10:00:00Z");
            assertThat(payload.get("batteryPct").asInt()).isEqualTo(64);
            assertThat(payload.get("charging").asBoolean()).isTrue();
            assertThat(payload.get("lat").asDouble()).isEqualTo(40.631);
            assertThat(payload.get("lon").asDouble()).isEqualTo(-8.659);
            assertThat(payload.get("terminalId").asString()).isEqualTo("library");
            assertThat(payload.get("locked").asBoolean()).isTrue();
        }
    }

    @Test
    @DisplayName("A riding bike is sent with a null terminalId")
    void testRidingBikeHasNullTerminal() throws Exception {
        String url = MosquittoBroker.url();
        try (var probe = new MqttProbe(url, "fleet/+/telemetry");
             var publisher = new MqttTelemetryPublisher(url, "it-riding", "fleet")) {
            publisher.connect(Duration.ofMillis(200));

            publisher.publishTelemetry(new TelemetryMessage("UVS-0007", "2026-11-26T10:00:00Z", 58, false,
                40.632, -8.658, null, false));

            assertThat(probe.awaitMessage(r -> r.topic().equals("fleet/UVS-0007/telemetry"), WAIT)).isTrue();
            JsonNode payload = probe.received().getFirst().payload();
            assertThat(payload.has("terminalId")).isTrue();
            assertThat(payload.get("terminalId").isNull()).isTrue();
            assertThat(payload.get("locked").asBoolean()).isFalse();
        }
    }

    @Test
    @DisplayName("Fault events go to fleet/{vehicleId}/events with type FAULT and the code")
    void testEventContract() throws Exception {
        String url = MosquittoBroker.url();
        try (var probe = new MqttProbe(url, "fleet/+/events");
             var publisher = new MqttTelemetryPublisher(url, "it-events", "fleet")) {
            publisher.connect(Duration.ofMillis(200));

            publisher.publishEvent(FaultEvent.fault("UVS-0042", "2026-11-26T10:00:05Z", FaultCode.BRAKE));

            assertThat(probe.awaitMessage(r -> r.topic().equals("fleet/UVS-0042/events"), WAIT)).isTrue();
            JsonNode payload = probe.received().getFirst().payload();
            assertThat(payload.get("vehicleId").asString()).isEqualTo("UVS-0042");
            assertThat(payload.get("timestamp").asString()).isEqualTo("2026-11-26T10:00:05Z");
            assertThat(payload.get("type").asString()).isEqualTo("FAULT");
            assertThat(payload.get("code").asString()).isEqualTo("BRAKE");
        }
    }

    @Test
    @DisplayName("Without a broker, publishing drops the message instead of stopping the simulation")
    void testPublishWithoutBroker() {
        try (var publisher = new MqttTelemetryPublisher("tcp://localhost:1", "it-offline", "fleet")) {
            TelemetryMessage message = new TelemetryMessage("UVS-0001", "2026-11-26T10:00:00Z", 50, true, 0, 0, "a", true);

            assertThat(publisher.isConnected()).isFalse();
            assertThatNoException().isThrownBy(() -> {
                publisher.publishTelemetry(message);
                publisher.publishTelemetry(message);
                publisher.publishEvent(FaultEvent.fault("UVS-0001", "2026-11-26T10:00:00Z", FaultCode.LOCK));
            });
        }
    }

    @Test
    @DisplayName("Connecting keeps retrying until the broker answers, and stops when interrupted")
    void testConnectRetriesUntilInterrupted() throws Exception {
        try (var publisher = new MqttTelemetryPublisher("tcp://localhost:1", "it-retry", "fleet")) {
            Thread connecting = Thread.ofPlatform().start(() -> {
                try {
                    publisher.connect(Duration.ofMillis(50));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });

            Thread.sleep(300);
            assertThat(connecting.isAlive()).isTrue();
            connecting.interrupt();
            connecting.join(Duration.ofSeconds(5));

            assertThat(connecting.isAlive()).isFalse();
            assertThat(publisher.isConnected()).isFalse();
        }
    }

    @Test
    @DisplayName("A broker that stops confirming messages does not block the simulation")
    void testBrokerThatNeverConfirms() throws Exception {
        try (var broker = new SilentBroker();
             var publisher = new MqttTelemetryPublisher(broker.url(), "it-silent", "fleet")) {
            publisher.connect(Duration.ofMillis(200));

            assertTimeoutPreemptively(Duration.ofSeconds(10),
                () -> publisher.publishEvent(FaultEvent.fault("UVS-0001", "2026-11-26T10:00:00Z", FaultCode.BRAKE)));
        }
    }

    @Test
    @DisplayName("Stopping does not wait for a broker that never confirms, so the container stops in time")
    void testCloseWithBrokerThatNeverConfirms() throws Exception {
        try (var broker = new SilentBroker()) {
            var publisher = new MqttTelemetryPublisher(broker.url(), "it-silent-close", "fleet");
            publisher.connect(Duration.ofMillis(200));
            publisher.publishEvent(FaultEvent.fault("UVS-0001", "2026-11-26T10:00:00Z", FaultCode.BRAKE));

            // Docker kills a container 10 seconds after asking it to stop.
            assertTimeoutPreemptively(Duration.ofSeconds(5), publisher::close);
        }
    }

    @Test
    @DisplayName("An invalid broker URL is rejected")
    void testInvalidUrl() {
        assertThatThrownBy(() -> new MqttTelemetryPublisher("not a url", "it-invalid", "fleet"))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
