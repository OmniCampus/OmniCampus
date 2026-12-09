package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.eclipse.paho.client.mqttv3.IMqttActionListener;
import org.eclipse.paho.client.mqttv3.IMqttAsyncClient;
import org.eclipse.paho.client.mqttv3.IMqttToken;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;

import pt.ua.tqs.omnicampus.adapter.mqtt.MqttTelemetryAdapter;
import pt.ua.tqs.omnicampus.adapter.mqtt.MqttTelemetryProperties;
import pt.ua.tqs.omnicampus.domain.FaultEvent;
import pt.ua.tqs.omnicampus.domain.TelemetryReading;
import pt.ua.tqs.omnicampus.service.TelemetryPort;

class MqttTelemetryAdapterTest {

    private static final String TOPIC = "fleet/+/telemetry";
    private static final String EVENTS_TOPIC = "fleet/+/events";
    private static final String MESSAGE = """
        {"vehicleId":"UVS-0042","timestamp":"2026-11-26T10:00:00Z","batteryPct":64,"charging":true,
         "lat":40.631,"lon":-8.6592,"terminalId":"library","locked":true}""";
    private static final String FAULT = """
        {"vehicleId":"UVS-0042","timestamp":"2026-11-26T10:00:05Z","type":"FAULT","code":"BRAKE"}""";

    private final TelemetryPort port = mock(TelemetryPort.class);
    private final IMqttAsyncClient client = mock(IMqttAsyncClient.class);
    private final MqttTelemetryAdapter adapter = new MqttTelemetryAdapter(port,
        new MqttTelemetryProperties(true, "tcp://broker:1883", TOPIC, EVENTS_TOPIC, "platform", Duration.ofMillis(20)),
        client);

    @AfterEach
    void stop() {
        adapter.stop();
    }

    private static MqttMessage message(String json) {
        return new MqttMessage(json.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("A valid message is handed to the telemetry port as a reading")
    void testValidMessageGoesToPort() {
        adapter.messageArrived("fleet/UVS-0042/telemetry", message(MESSAGE));

        ArgumentCaptor<TelemetryReading> reading = ArgumentCaptor.forClass(TelemetryReading.class);
        verify(port).accept(reading.capture());
        assertThat(reading.getValue().frameNumber()).isEqualTo("UVS-0042");
        verify(port, never()).rejectInvalid(anyString());
    }

    @Test
    @DisplayName("An invalid message is reported to the port as invalid, not accepted (BR-32)")
    void testInvalidMessageIsRejected() {
        adapter.messageArrived("fleet/UVS-0042/telemetry", message("{\"vehicleId\":"));

        verify(port).rejectInvalid(anyString());
        verify(port, never()).accept(any());
    }

    @Test
    @DisplayName("An exception while processing one message never reaches the MQTT client")
    void testExceptionIsContained() {
        when(port.accept(any())).thenThrow(new IllegalStateException("database down"));

        assertThatNoException().isThrownBy(() -> adapter.messageArrived("fleet/UVS-0042/telemetry", message(MESSAGE)));
    }

    @Test
    @DisplayName("A message of fleet/{id}/events is handed to the port as a fault, not as a reading (SCRUM-82)")
    void testFaultGoesToPort() {
        adapter.messageArrived("fleet/UVS-0042/events", message(FAULT));

        ArgumentCaptor<FaultEvent> fault = ArgumentCaptor.forClass(FaultEvent.class);
        verify(port).acceptFault(fault.capture());
        assertThat(fault.getValue().frameNumber()).isEqualTo("UVS-0042");
        assertThat(fault.getValue().code()).isEqualTo("BRAKE");
        verify(port, never()).accept(any());
    }

    @Test
    @DisplayName("The fault topic is the configured filter, not a fixed /events suffix (SCRUM-82)")
    void testFaultTopicFollowsTheConfiguration() {
        String configured = "fleet/+/faults";
        MqttTelemetryAdapter custom = new MqttTelemetryAdapter(port,
            new MqttTelemetryProperties(true, "tcp://broker:1883", TOPIC, configured, "platform",
                Duration.ofMillis(20)), client);
        try {
            custom.handle("fleet/UVS-0042/faults", FAULT.getBytes(StandardCharsets.UTF_8));
        } finally {
            custom.stop();
        }

        ArgumentCaptor<FaultEvent> fault = ArgumentCaptor.forClass(FaultEvent.class);
        verify(port).acceptFault(fault.capture());
        assertThat(fault.getValue().code()).isEqualTo("BRAKE");
        verify(port, never()).accept(any());
    }

    @Test
    @DisplayName("A fault that races another one is a duplicate, logged as INFO, not an error (SCRUM-82)")
    void testDuplicateFaultIsLoggedAsInfo() {
        Logger logger = (Logger) LoggerFactory.getLogger(MqttTelemetryAdapter.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            when(port.acceptFault(any())).thenThrow(
                new DataIntegrityViolationException("duplicate key: uq_tickets_open_fault"));

            assertThatNoException().isThrownBy(
                () -> adapter.messageArrived("fleet/UVS-0042/events", message(FAULT)));

            assertThat(appender.list).anyMatch(event -> event.getLevel() == Level.INFO
                && event.getFormattedMessage().contains("duplicate fault event"));
            assertThat(appender.list).noneMatch(event -> event.getLevel() == Level.ERROR);
        } finally {
            logger.detachAppender(appender);
        }
    }

    @Test
    @DisplayName("An invalid fault event is reported as invalid, not accepted (BR-32)")
    void testInvalidFaultIsRejected() {
        adapter.messageArrived("fleet/UVS-0042/events", message(FAULT.replace("\"type\":\"FAULT\"", "\"type\":\"X\"")));

        verify(port).rejectInvalid(anyString());
        verify(port, never()).acceptFault(any());
    }

    @Test
    @DisplayName("The subscriptions are renewed on the first connection and on every reconnection")
    void testSubscribesOnEveryConnection() throws MqttException {
        adapter.connectComplete(false, "tcp://broker:1883");
        adapter.connectionLost(new MqttException(MqttException.REASON_CODE_CONNECTION_LOST));
        adapter.connectComplete(true, "tcp://broker:1883");

        ArgumentCaptor<IMqttActionListener> listener = ArgumentCaptor.forClass(IMqttActionListener.class);
        verify(client, times(2)).subscribe(eq(TOPIC), eq(0), isNull(), listener.capture());
        verify(client, times(2)).subscribe(eq(EVENTS_TOPIC), eq(1), isNull(), listener.capture());
        assertThat(adapter.isSubscribed()).isFalse();
        listener.getAllValues().forEach(each -> each.onSuccess(mock(IMqttToken.class)));
        assertThat(adapter.isSubscribed()).isTrue();
        listener.getValue().onFailure(mock(IMqttToken.class), new MqttException(MqttException.REASON_CODE_SUBSCRIBE_FAILED));
    }

    @Test
    @DisplayName("Connecting is retried in the background until the broker answers")
    void testConnectRetries() throws MqttException {
        when(client.connect(any(MqttConnectOptions.class), isNull(), any())).thenAnswer(invocation -> {
            IMqttActionListener callback = invocation.getArgument(2);
            callback.onFailure(mock(IMqttToken.class), new MqttException(MqttException.REASON_CODE_SERVER_CONNECT_ERROR));
            return mock(IMqttToken.class);
        });

        adapter.start();

        verify(client, timeout(2000).atLeast(3)).connect(any(MqttConnectOptions.class), isNull(), any());
        assertThat(adapter.isRunning()).isTrue();
        assertThat(adapter.isSubscribed()).isFalse();
    }

    @Test
    @DisplayName("A failed connection attempt that throws is retried too; stopping ends the attempts")
    void testConnectThrowsThenStop() throws MqttException {
        when(client.connect(any(MqttConnectOptions.class), isNull(), any()))
            .thenThrow(new MqttException(MqttException.REASON_CODE_CLIENT_EXCEPTION));

        adapter.start();
        verify(client, timeout(2000).atLeast(2)).connect(any(MqttConnectOptions.class), isNull(), any());
        adapter.stop();

        assertThat(adapter.isRunning()).isFalse();
        verify(client).close();
    }

    @Test
    @DisplayName("Once connected, no further attempts are made; stopping disconnects")
    void testConnectedThenStop() throws MqttException {
        when(client.connect(any(MqttConnectOptions.class), isNull(), any())).thenAnswer(invocation -> {
            IMqttActionListener callback = invocation.getArgument(2);
            callback.onSuccess(mock(IMqttToken.class));
            return mock(IMqttToken.class);
        });
        when(client.isConnected()).thenReturn(false, true);
        when(client.disconnect()).thenReturn(mock(IMqttToken.class));

        adapter.start();
        verify(client, timeout(2000)).connect(any(MqttConnectOptions.class), isNull(), any());
        adapter.stop();

        verify(client).disconnect();
        verify(client).close();
    }
}
