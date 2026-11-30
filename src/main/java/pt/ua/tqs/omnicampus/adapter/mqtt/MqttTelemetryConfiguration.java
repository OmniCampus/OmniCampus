package pt.ua.tqs.omnicampus.adapter.mqtt;

import java.util.UUID;

import org.eclipse.paho.client.mqttv3.MqttAsyncClient;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import pt.ua.tqs.omnicampus.service.TelemetryPort;

/** Creates the MQTT telemetry adapter unless {@code app.telemetry.mqtt.enabled} is false. */
@Configuration
@EnableConfigurationProperties(MqttTelemetryProperties.class)
@ConditionalOnProperty(prefix = "app.telemetry.mqtt", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MqttTelemetryConfiguration {

    @Bean
    public MqttTelemetryAdapter mqttTelemetryAdapter(TelemetryPort port, MqttTelemetryProperties properties) {
        try {
            // A unique suffix, so two platform instances (or a restart before the broker notices) never share an id.
            String clientId = properties.clientId() + "-" + UUID.randomUUID().toString().substring(0, 8);
            return new MqttTelemetryAdapter(port, properties,
                new MqttAsyncClient(properties.url(), clientId, new MemoryPersistence()));
        } catch (MqttException e) {
            throw new IllegalStateException("invalid MQTT broker URL " + properties.url(), e);
        }
    }
}
