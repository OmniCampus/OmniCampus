package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** The operator's lifecycle commands (SCRUM-72, BR-26) through the API, against PostgreSQL. */
class BikeLifecycleIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    private ApiFixture api;

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
    }

    private ResultActions command(String bearer, String bike, String command) throws Exception {
        return mvc.perform(patch("/api/bikes/" + bike + "/" + command).header("Authorization", bearer));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Anonymous requests for a lifecycle command get 401")
    @ValueSource(strings = {"activate", "deactivate", "retire"})
    void testAnonymous(String command) throws Exception {
        mvc.perform(patch("/api/bikes/b/" + command)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Only operators and admins change the lifecycle of a bike")
    @EnumSource(value = Role.class, names = {"END_USER", "TECHNICIAN", "CLIENT_MANAGER"})
    void testForbiddenRoles(Role role) throws Exception {
        String bike = api.bike(api.terminal(5), "SHORT");

        command(api.bearer(api.user(role)), bike, "activate").andExpect(status().isForbidden());
        assertThat(api.bikeState(bike)).isEqualTo("MAINTENANCE");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Operators and admins activate, deactivate and retire a bike (BR-26)")
    @EnumSource(value = Role.class, names = {"OPERATOR", "ADMIN"})
    void testLifecycle(Role role) throws Exception {
        String bearer = api.bearer(api.user(role));
        String bike = api.bike(api.terminal(5), "SHORT");

        command(bearer, bike, "activate").andExpect(status().isOk()).andExpect(jsonPath("$.state").value("AVAILABLE"));
        command(bearer, bike, "deactivate").andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("MAINTENANCE"));
        command(bearer, bike, "retire").andExpect(status().isOk()).andExpect(jsonPath("$.state").value("RETIRED"));
        command(bearer, bike, "activate").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("cannot move a bike from RETIRED to AVAILABLE"));
    }

    @Test
    @DisplayName("A retired bike frees its dock, so the terminal can be deactivated (BR-27)")
    void testRetiredBikeFreesItsDock() throws Exception {
        String terminal = api.terminal(1);
        String bike = api.bike(terminal, "SHORT");

        command(api.operator(), bike, "retire").andExpect(status().isOk());

        mvc.perform(get("/api/terminals").header("Authorization", api.operator()))
            .andExpect(jsonPath("$[?(@.id=='" + terminal + "')].freeDocks").value(Matchers.hasItem(1)));
        mvc.perform(patch("/api/terminals/" + terminal + "/deactivate").header("Authorization", api.operator()))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("A bike in use cannot be retired, and one with an open ticket cannot be activated")
    void testRejections() throws Exception {
        String inUse = api.availableBike();
        api.startRide(api.endUser(), inUse).andExpect(status().isCreated());
        String repaired = api.bike(api.terminal(5), "SHORT");
        mvc.perform(post("/api/tickets").header("Authorization", api.operator()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"bikeId\":\"%s\",\"severity\":\"NORMAL\"}".formatted(repaired)))
            .andExpect(status().isCreated());

        command(api.operator(), inUse, "retire").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("cannot move a bike from IN_USE to RETIRED"));
        command(api.operator(), repaired, "activate").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("bike has an open ticket"));
        command(api.operator(), "no-such-bike", "activate").andExpect(status().isNotFound());
        assertThat(api.bikeState(inUse)).isEqualTo("IN_USE");
        assertThat(api.bikeState(repaired)).isEqualTo("MAINTENANCE");
    }
}
