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
    private String flat;

    /** A 6-dock terminal with a charged e-bike, a flat cargo bike, a bike in maintenance and a plan bike. */
    @BeforeEach
    void setUp() throws Exception {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
        terminal = api.terminal(6);
        charged = docked("SHORT", "E_BIKE", "AVAILABLE", 80);
        flat = docked("SHORT", "CARGO_BIKE", "AVAILABLE", 15);
        docked("SHORT", "E_BIKE", "MAINTENANCE", 90);
        docked("PLAN", "E_BIKE", "AVAILABLE", 90);
    }

    private String docked(String usage, String type, String state, int battery) throws Exception {
        String bike = api.bike(terminal, usage, type);
        jdbc.update("UPDATE bikes SET state = ?, last_telemetry_at = now(), battery_pct = ? WHERE id = ?", state,
            battery, bike);
        return bike;
    }

    private ResultActions details(Role role, String id) throws Exception {
        return mvc.perform(get("/api/terminals/" + id).header("Authorization", api.bearer(api.user(role))));
    }

    @Test
    @DisplayName("The details list the short-use bikes with type, battery and whether each is available or charging")
    void testDetails() throws Exception {
        details(Role.END_USER, terminal)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(terminal))
            .andExpect(jsonPath("$.bikes.length()").value(2))
            .andExpect(jsonPath("$.bikes[0].id").value(charged))
            .andExpect(jsonPath("$.bikes[0].type").value("E_BIKE"))
            .andExpect(jsonPath("$.bikes[0].batteryPct").value(80))
            .andExpect(jsonPath("$.bikes[0].offer").value("AVAILABLE"))
            .andExpect(jsonPath("$.bikes[0].reservable").value(true))
            .andExpect(jsonPath("$.bikes[1].id").value(flat))
            .andExpect(jsonPath("$.bikes[1].type").value("CARGO_BIKE"))
            .andExpect(jsonPath("$.bikes[1].offer").value("CHARGING"))
            .andExpect(jsonPath("$.bikes[1].reservable").value(false));
    }

    @Test
    @DisplayName("Free docks count every bike in a dock, also those not listed")
    void testFreeDocks() throws Exception {
        details(Role.END_USER, terminal)
            .andExpect(jsonPath("$.docks").value(6))
            .andExpect(jsonPath("$.freeDocks").value(2));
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
