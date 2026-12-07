package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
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

import pt.ua.tqs.omnicampus.domain.AvailabilityCriteria;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.TerminalBikeCount;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

class AvailabilityIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private BikeRepository bikeRepository;

    /** The database is shared by the whole run, so names and frame numbers are unique per test. */
    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private String bearer(Role role) {
        return "Bearer " + tokenProvider.generateToken(role.name().toLowerCase() + "@uvs.example", role);
    }

    private String terminal() throws Exception {
        return terminal(10);
    }

    private String terminal(int docks) throws Exception {
        String body = """
            {"name":"%s","docks":%d,"latitude":40.63,"longitude":-8.65}""".formatted(unique("Terminal"), docks);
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
        // A ridden bike is not in a dock, so it has no terminal.
        jdbc.update("UPDATE bikes SET state = ?, last_telemetry_at = now(), battery_pct = 80,"
            + " terminal_id = CASE WHEN ? = 'IN_USE' THEN NULL ELSE terminal_id END WHERE id = ?",
            state, state, JsonPath.read(json, "$.id"));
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
            .andExpect(jsonPath(terminal + ".freeDocks").value(hasItem(10 - 6)))
            .andExpect(jsonPath(terminal + ".availability").value(hasItem("AVAILABLE")));
    }

    @ParameterizedTest(name = "type={0} -> {1}")
    @DisplayName("Filtering by type counts only the available bikes of that type")
    @CsvSource({"E_BIKE, 2", "CARGO_BIKE, 1", "ADAPTED_BIKE, 0"})
    void testFilterByType(String type, int expected) throws Exception {
        String id = mixedTerminal();

        mvc.perform(get("/api/terminals").param("type", type).header("Authorization", bearer(Role.END_USER)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.id=='" + id + "')].availableBikes").value(hasItem(expected)))
            // The state counts every type: a type with no bike on offer must not make the terminal look empty.
            .andExpect(jsonPath("$[?(@.id=='" + id + "')].availability").value(hasItem("AVAILABLE")));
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

    @ParameterizedTest(name = "battery {0}% -> {1} available")
    @DisplayName("An AVAILABLE bike is counted only at or above the battery threshold of 20 % (BR-04, SCRUM-50)")
    @CsvSource({"19, 0", "20, 1", "21, 1"})
    void testBatteryThresholdCounted(int battery, int expected) throws Exception {
        String id = terminal();
        bike(id, "E_BIKE", "SHORT", "AVAILABLE");
        jdbc.update("UPDATE bikes SET battery_pct = ? WHERE terminal_id = ?", battery, id);

        mvc.perform(get("/api/terminals").header("Authorization", bearer(Role.END_USER)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.id=='" + id + "')].availableBikes").value(hasItem(expected)))
            .andExpect(jsonPath("$[?(@.id=='" + id + "')].freeDocks").value(hasItem(10 - 1)));
    }

    @Test
    @DisplayName("A terminal without bikes shows no available bike and is empty")
    void testEmptyTerminal() throws Exception {
        String id = terminal();

        mvc.perform(get("/api/terminals").header("Authorization", bearer(Role.END_USER)))
            .andExpect(jsonPath("$[?(@.id=='" + id + "')].availableBikes").value(hasItem(0)))
            .andExpect(jsonPath("$[?(@.id=='" + id + "')].freeDocks").value(hasItem(10)))
            .andExpect(jsonPath("$[?(@.id=='" + id + "')].availability").value(hasItem("EMPTY")));
    }

    @Test
    @DisplayName("A terminal with no free dock is full, whatever is on offer in it")
    void testFullTerminal() throws Exception {
        String id = terminal(1);
        bike(id, "E_BIKE", "SHORT", "AVAILABLE");

        mvc.perform(get("/api/terminals").header("Authorization", bearer(Role.END_USER)))
            .andExpect(jsonPath("$[?(@.id=='" + id + "')].availableBikes").value(hasItem(1)))
            .andExpect(jsonPath("$[?(@.id=='" + id + "')].freeDocks").value(hasItem(0)))
            .andExpect(jsonPath("$[?(@.id=='" + id + "')].availability").value(hasItem("FULL")));
    }

    @Test
    @DisplayName("A deactivated terminal is not offered to end users, also when filtering by type")
    void testDeactivatedTerminalHidden() throws Exception {
        String id = terminal();
        mvc.perform(patch("/api/terminals/" + id + "/deactivate").header("Authorization", bearer(Role.OPERATOR)))
            .andExpect(status().isOk());

        mvc.perform(get("/api/terminals").param("type", "E_BIKE").header("Authorization", bearer(Role.END_USER)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.id=='" + id + "')]").isEmpty());
    }

    @Test
    @DisplayName("The availability query counts exactly the bikes the domain rule offers: every state, pool, telemetry age and battery")
    void testQueryAgreesWithTheDomainRule() throws Exception {
        String id = terminal(16);
        for (BikeState state : BikeState.values()) {
            for (BikeUsage usage : BikeUsage.values()) {
                bike(id, "E_BIKE", usage.name(), state.name());
            }
        }

        // A second AVAILABLE short-use bike whose telemetry is too old (BR-04, SCRUM-81).
        bike(id, "E_BIKE", "SHORT", "AVAILABLE");
        jdbc.update("UPDATE bikes SET last_telemetry_at = now() - interval '10 minutes' WHERE id = (SELECT min(id)"
            + " FROM bikes WHERE terminal_id = ? AND state = 'AVAILABLE' AND bike_usage = 'SHORT')", id);
        // Two more AVAILABLE short-use bikes with fresh telemetry: one just below the battery threshold, one with no
        // battery reported (SCRUM-50).
        bike(id, "E_BIKE", "SHORT", "AVAILABLE");
        bike(id, "E_BIKE", "SHORT", "AVAILABLE");
        jdbc.update("UPDATE bikes SET battery_pct = 19 WHERE id = (SELECT min(id) FROM bikes WHERE terminal_id = ?"
            + " AND state = 'AVAILABLE' AND bike_usage = 'SHORT' AND last_telemetry_at > now() - interval '1 minute')", id);
        jdbc.update("UPDATE bikes SET battery_pct = NULL WHERE id = (SELECT max(id) FROM bikes WHERE terminal_id = ?"
            + " AND state = 'AVAILABLE' AND bike_usage = 'SHORT' AND battery_pct = 80"
            + " AND last_telemetry_at > now() - interval '1 minute')", id);
        AvailabilityCriteria criteria = new AvailabilityCriteria(Instant.now().minus(Duration.ofMinutes(5)), 20);

        long offered = bikeRepository.findAll().stream()
            .filter(b -> b.getTerminal() != null && b.getTerminal().getId().equals(id))
            .filter(b -> b.isAvailableForShortUse(criteria))
            .count();
        TerminalBikeCount row = bikeRepository.countDockedByTerminalAndType(BikeState.AVAILABLE, BikeUsage.SHORT,
                criteria.telemetrySince(), criteria.batteryThreshold())
            .stream().filter(r -> r.terminalId().equals(id) && r.type() == BikeType.E_BIKE)
            .findFirst().orElseThrow();

        // Every state in both pools plus the stale, low-battery and unknown-battery bikes, minus the two bikes in
        // use, which are out riding.
        assertThat(row.docked()).isEqualTo(BikeState.values().length * BikeUsage.values().length - 2 + 3);
        assertThat(row.available()).isEqualTo(offered).isEqualTo(1);
    }
}
