package pt.ua.tqs.omnicampus.integration;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

class AvailabilityIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private JdbcTemplate jdbc;

    /** The database is shared by the whole run, so names and frame numbers are unique per test. */
    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private String bearer(Role role) {
        return "Bearer " + tokenProvider.generateToken(role.name().toLowerCase() + "@uvs.example", role);
    }

    private String terminal() throws Exception {
        String body = """
            {"name":"%s","docks":10,"latitude":40.63,"longitude":-8.65}""".formatted(unique("Terminal"));
        String json = mvc.perform(post("/api/terminals").header("Authorization", bearer(Role.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.id");
    }

    /**
     * Registers a bike, then sets its state directly: the lifecycle commands are SCRUM-72. The bike also gets a
     * fresh telemetry time, as if the simulator had just reported it (BR-04, SCRUM-81).
     */
    private void bike(String terminalId, String type, String usage, String state) throws Exception {
        String body = """
            {"frameNumber":"%s","type":"%s","usage":"%s","terminalId":"%s"}"""
            .formatted(unique("AV"), type, usage, terminalId);
        String json = mvc.perform(post("/api/bikes").header("Authorization", bearer(Role.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        jdbc.update("UPDATE bikes SET state = ?, last_telemetry_at = now() WHERE id = ?", state,
            JsonPath.read(json, "$.id"));
    }

    private String mixedTerminal() throws Exception {
        String id = terminal();
        bike(id, "E_BIKE", "SHORT", "AVAILABLE");
        bike(id, "E_BIKE", "SHORT", "AVAILABLE");
        bike(id, "CARGO_BIKE", "SHORT", "AVAILABLE");
        bike(id, "ADAPTED_BIKE", "SHORT", "MAINTENANCE");
        bike(id, "E_BIKE", "SHORT", "RESERVED");
        bike(id, "E_BIKE", "PLAN", "AVAILABLE");
        return id;
    }

    @Test
    @DisplayName("An end user sees the available bikes of each terminal, per type, and its free docks")
    void testAvailabilityPerTerminal() throws Exception {
        String id = mixedTerminal();
        String terminal = "$[?(@.id=='" + id + "')]";

        mvc.perform(get("/api/terminals").header("Authorization", bearer(Role.END_USER)))
            .andExpect(status().isOk())
            .andExpect(jsonPath(terminal + ".availableBikes").value(hasItem(3)))
            .andExpect(jsonPath(terminal + ".availableByType.E_BIKE").value(hasItem(2)))
            .andExpect(jsonPath(terminal + ".availableByType.CARGO_BIKE").value(hasItem(1)))
            .andExpect(jsonPath(terminal + ".availableByType.ADAPTED_BIKE").value(hasItem(0)))
            .andExpect(jsonPath(terminal + ".freeDocks").value(hasItem(10 - 6)));
    }

    @ParameterizedTest(name = "type={0} -> {1}")
    @DisplayName("Filtering by type counts only the available bikes of that type")
    @CsvSource({"E_BIKE, 2", "CARGO_BIKE, 1", "ADAPTED_BIKE, 0"})
    void testFilterByType(String type, int expected) throws Exception {
        String id = mixedTerminal();

        mvc.perform(get("/api/terminals").param("type", type).header("Authorization", bearer(Role.END_USER)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.id=='" + id + "')].availableBikes").value(hasItem(expected)));
    }

    @Test
    @DisplayName("An unknown bike type is rejected with a validation error")
    void testUnknownType() throws Exception {
        mvc.perform(get("/api/terminals").param("type", "SCOOTER").header("Authorization", bearer(Role.END_USER)))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("An AVAILABLE bike without fresh telemetry is not counted (BR-04)")
    void testStaleTelemetryNotCounted() throws Exception {
        String id = terminal();
        bike(id, "E_BIKE", "SHORT", "AVAILABLE");
        bike(id, "E_BIKE", "SHORT", "AVAILABLE");
        jdbc.update("UPDATE bikes SET last_telemetry_at = now() - interval '5 minutes' WHERE terminal_id = ?"
            + " AND id = (SELECT min(id) FROM bikes WHERE terminal_id = ?)", id, id);

        mvc.perform(get("/api/terminals").header("Authorization", bearer(Role.END_USER)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.id=='" + id + "')].availableBikes").value(hasItem(1)))
            .andExpect(jsonPath("$[?(@.id=='" + id + "')].freeDocks").value(hasItem(10 - 2)));
    }

    @Test
    @DisplayName("A terminal without bikes shows no available bike")
    void testEmptyTerminal() throws Exception {
        String id = terminal();

        mvc.perform(get("/api/terminals").header("Authorization", bearer(Role.END_USER)))
            .andExpect(jsonPath("$[?(@.id=='" + id + "')].availableBikes").value(hasItem(0)))
            .andExpect(jsonPath("$[?(@.id=='" + id + "')].freeDocks").value(hasItem(10)));
    }
}
