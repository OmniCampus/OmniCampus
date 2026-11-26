package pt.ua.tqs.omnicampus.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** The REST side of SCRUM-81: the ingestion counters and the telemetry fields of a bike. */
class TelemetryApiIT extends AbstractOmniCampusIT {

    private static final String COUNTERS = "/api/operator/telemetry";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    private String bearer(Role role) {
        return "Bearer " + tokenProvider.generateToken(role.name().toLowerCase() + "@uvs.example", role);
    }

    @Test
    @DisplayName("Anonymous requests for the counters get 401")
    void testAnonymous() throws Exception {
        mvc.perform(get(COUNTERS)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("End users and client managers cannot read the counters")
    @EnumSource(value = Role.class, names = {"END_USER", "CLIENT_MANAGER"})
    void testForbiddenRoles(Role role) throws Exception {
        mvc.perform(get(COUNTERS).header("Authorization", bearer(role))).andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Operators, technicians and admins read the applied and discarded readings by reason (BR-32)")
    @EnumSource(value = Role.class, names = {"OPERATOR", "TECHNICIAN", "ADMIN"})
    void testAllowedRoles(Role role) throws Exception {
        mvc.perform(get(COUNTERS).header("Authorization", bearer(role)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.applied").isNumber())
            .andExpect(jsonPath("$.discarded.UNKNOWN_BIKE").isNumber())
            .andExpect(jsonPath("$.discarded.INVALID").isNumber())
            .andExpect(jsonPath("$.discarded.OUT_OF_ORDER").isNumber())
            .andExpect(jsonPath("$.discarded.APPLIED").doesNotExist());
    }

    @Test
    @DisplayName("A bike that never reported has no battery or reading time, and is at its terminal, locked")
    void testBikeWithoutTelemetry() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String terminal = JsonPath.read(mvc.perform(post("/api/terminals").header("Authorization", bearer(Role.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"T-" + suffix + "\",\"docks\":4,\"latitude\":40.6,\"longitude\":-8.6}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        String bike = JsonPath.read(mvc.perform(post("/api/bikes").header("Authorization", bearer(Role.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"frameNumber\":\"NT-" + suffix + "\",\"type\":\"E_BIKE\",\"usage\":\"SHORT\",\"terminalId\":\""
                    + terminal + "\"}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");

        mvc.perform(get("/api/bikes/" + bike).header("Authorization", bearer(Role.OPERATOR)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.batteryPct").value(Matchers.nullValue()))
            .andExpect(jsonPath("$.lastTelemetryAt").value(Matchers.nullValue()))
            .andExpect(jsonPath("$.latitude").value(40.6))
            .andExpect(jsonPath("$.longitude").value(-8.6))
            .andExpect(jsonPath("$.locked").value(true))
            .andExpect(jsonPath("$.charging").value(false));
    }
}
