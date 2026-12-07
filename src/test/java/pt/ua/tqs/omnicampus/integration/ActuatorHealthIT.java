package pt.ua.tqs.omnicampus.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** The health endpoint used by the deployment check and the availability probe (SCRUM-20, SLO7). */
class ActuatorHealthIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Test
    @DisplayName("The health endpoint answers UP without a token, so the deploy job and the probe can call it")
    void testHealthIsPublicAndUp() throws Exception {
        mvc.perform(get("/actuator/health"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    @DisplayName("The health endpoint does not reveal its components to anonymous callers")
    void testHealthHidesDetails() throws Exception {
        mvc.perform(get("/actuator/health"))
            .andExpect(jsonPath("$.components").doesNotExist())
            .andExpect(jsonPath("$.details").doesNotExist());
    }

    @ParameterizedTest(name = "/actuator/{0} is not exposed, even to an admin")
    @DisplayName("No other actuator endpoint is exposed")
    @ValueSource(strings = {"env", "beans", "configprops", "heapdump", "loggers", "mappings"})
    void testOtherEndpointsNotExposed(String endpoint) throws Exception {
        String admin = "Bearer " + tokenProvider.generateToken("admin@uvs.example", Role.ADMIN);

        mvc.perform(get("/actuator/" + endpoint).header("Authorization", admin))
            .andExpect(status().isNotFound());
    }
}
