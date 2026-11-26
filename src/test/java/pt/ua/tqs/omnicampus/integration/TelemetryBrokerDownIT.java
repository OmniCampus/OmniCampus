package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import pt.ua.tqs.omnicampus.adapter.mqtt.MqttTelemetryAdapter;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** The platform does not depend on the simulator or the broker (SCRUM-80 "Own container", SCRUM-81). */
class TelemetryBrokerDownIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private MqttTelemetryAdapter adapter;

    @DynamicPropertySource
    static void unreachableBroker(DynamicPropertyRegistry registry) {
        registry.add("app.telemetry.mqtt.enabled", () -> "true");
        registry.add("app.telemetry.mqtt.url", () -> "tcp://localhost:1");
        registry.add("app.telemetry.mqtt.retry-interval", () -> "200ms");
    }

    @Test
    @DisplayName("With the broker unreachable the platform starts and serves requests, retrying in the background")
    void testStartsWithoutBroker() throws Exception {
        mvc.perform(get("/api/terminals").header("Authorization",
                "Bearer " + tokenProvider.generateToken("ines.carvalho@uvs.example", Role.END_USER)))
            .andExpect(status().isOk());

        assertThat(adapter.isRunning()).isTrue();
        assertThat(adapter.isSubscribed()).isFalse();
    }
}
