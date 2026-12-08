package pt.ua.tqs.omnicampus.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** The details of a terminal (SCRUM-43): its short-use bikes with type, battery and offer, and its free docks. */
class TerminalDetailsIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    private ApiFixture api;
    private String terminal;
    private String charged;
    private String charging;
    private String stopped;
    private String reserved;
    private String maintenance;
    private String plan;

    /** A full 6-dock terminal: one bike in each way a docked bike can be shown. */
    @BeforeEach
    void setUp() throws Exception {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
        terminal = api.terminal(6);
        charged = docked("SHORT", "E_BIKE", "AVAILABLE", 80, false);
        charging = docked("SHORT", "CARGO_BIKE", "AVAILABLE", 15, true);
        stopped = docked("SHORT", "E_BIKE", "AVAILABLE", 10, false);
        reserved = docked("SHORT", "E_BIKE", "RESERVED", 70, false);
        maintenance = docked("SHORT", "E_BIKE", "MAINTENANCE", 90, false);
        plan = docked("PLAN", "E_BIKE", "AVAILABLE", 90, false);
    }

    private String docked(String usage, String type, String state, int battery, boolean charges) throws Exception {
        String bike = api.bike(terminal, usage, type);
        jdbc.update("UPDATE bikes SET state = ?, last_telemetry_at = now(), battery_pct = ?, charging = ? WHERE id = ?",
            state, battery, charges, bike);
        return bike;
    }

    private ResultActions details(Role role, String id) throws Exception {
        return mvc.perform(get("/api/terminals/" + id).header("Authorization", api.bearer(api.user(role))));
    }

    @Test
    @DisplayName("The details list every bike in the docks, the available ones first, each with why it can or cannot be taken")
    void testDetails() throws Exception {
        details(Role.END_USER, terminal)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(terminal))
            .andExpect(jsonPath("$.bikes.length()").value(6))
            .andExpect(jsonPath("$.bikes[0].id").value(charged))
            .andExpect(jsonPath("$.bikes[0].type").value("E_BIKE"))
            .andExpect(jsonPath("$.bikes[0].batteryPct").value(80))
            .andExpect(jsonPath("$.bikes[0].offer").value("AVAILABLE"))
            .andExpect(jsonPath("$.bikes[1].id").value(charging))
            .andExpect(jsonPath("$.bikes[1].type").value("CARGO_BIKE"))
            .andExpect(jsonPath("$.bikes[1].offer").value("CHARGING"))
            .andExpect(jsonPath("$.bikes[2].id").value(stopped))
            .andExpect(jsonPath("$.bikes[2].offer").value("NOT_CHARGING"))
            .andExpect(jsonPath("$.bikes[3].id").value(reserved))
            .andExpect(jsonPath("$.bikes[3].offer").value("RESERVED"))
            .andExpect(jsonPath("$.bikes[4].id").value(maintenance))
            .andExpect(jsonPath("$.bikes[4].offer").value("IN_MAINTENANCE"))
            .andExpect(jsonPath("$.bikes[5].id").value(plan))
            .andExpect(jsonPath("$.bikes[5].offer").value("PLAN_BIKE"));
    }

    @Test
    @DisplayName("A terminal with a bike in every dock has no free dock")
    void testNoFreeDock() throws Exception {
        details(Role.END_USER, terminal)
            .andExpect(jsonPath("$.docks").value(6))
            .andExpect(jsonPath("$.freeDocks").value(0));
    }

    @Test
    @DisplayName("An empty terminal has all its docks free and no bike")
    void testAllFree() throws Exception {
        details(Role.END_USER, api.terminal(3))
            .andExpect(jsonPath("$.docks").value(3))
            .andExpect(jsonPath("$.freeDocks").value(3))
            .andExpect(jsonPath("$.bikes.length()").value(0));
    }

    @Test
    @DisplayName("A deactivated terminal is 404 for end users, as it is not listed for them; staff still read it")
    void testDeactivated() throws Exception {
        String empty = api.terminal(3);
        mvc.perform(patch("/api/terminals/" + empty + "/deactivate").header("Authorization", api.operator()))
            .andExpect(status().isOk());

        details(Role.END_USER, empty).andExpect(status().isNotFound());
        details(Role.OPERATOR, empty).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
    }

    @Test
    @DisplayName("An unknown terminal is 404 with Problem Details")
    void testUnknown() throws Exception {
        details(Role.END_USER, "no-such-terminal")
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("terminal not found"));
    }

    @Test
    @DisplayName("Without a token the details are 401")
    void testAnonymous() throws Exception {
        mvc.perform(get("/api/terminals/" + terminal)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Every signed-in role reads the details of an active terminal")
    @EnumSource(Role.class)
    void testEveryRole(Role role) throws Exception {
        details(role, terminal).andExpect(status().isOk());
    }
}
