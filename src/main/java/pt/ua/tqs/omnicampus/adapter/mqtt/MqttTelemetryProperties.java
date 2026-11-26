package pt.ua.tqs.omnicampus.adapter.mqtt;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the MQTT telemetry adapter ({@code app.telemetry.mqtt.*}).
 *
 * @param enabled       whether the platform subscribes at all (false in the {@code test} profile)
 * @param url           broker URL, e.g. {@code tcp://mqtt:1883}
 * @param topic         topic filter of the telemetry messages (architecture proposal, 2.3)
 * @param clientId      MQTT client id of the platform
 * @param retryInterval wait between connection attempts until the first connection succeeds
 */
@ConfigurationProperties("app.telemetry.mqtt")
public record MqttTelemetryProperties(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("tcp://localhost:1883") String url,
    @DefaultValue("fleet/+/telemetry") String topic,
    @DefaultValue("omnicampus-platform") String clientId,
    @DefaultValue("5s") Duration retryInterval
) {
}
