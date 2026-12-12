package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pt.ua.tqs.omnicampus.integration.ApiFixture.inMinutes;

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

import com.jayway.jsonpath.JsonPath;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** SCRUM-74, BR-28, BR-05: the operator relocates bikes between terminals through the API, against PostgreSQL. */
class RelocationIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    private ApiFixture api;
    private AppUser operator;

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
        // A relocation records who started it, so the operator has an account.
        operator = api.user(Role.OPERATOR);
    }

    private ResultActions relocate(String bike, String terminal, String token) throws Exception {
        return mvc.perform(post("/api/bikes/" + bike + "/relocations").header("Authorization", token)
            .contentType(MediaType.APPLICATION_JSON).content("{\"toTerminalId\":\"%s\"}".formatted(terminal)));
    }

    private ResultActions relocate(String bike, String terminal) throws Exception {
        return relocate(bike, terminal, api.bearer(operator));
    }

    private ResultActions arrival(String bike) throws Exception {
        return mvc.perform(patch("/api/bikes/" + bike + "/arrival").header("Authorization", api.bearer(operator)));
    }

    @Test
    @DisplayName("An available bike in transit cannot be reserved; once its arrival is confirmed it can again")
    void testInTransitThenArrival() throws Exception {
        String from = api.terminal(4);
        String to = api.terminal(4);
        String bike = api.availableBike(from);

        relocate(bike, to).andExpect(status().isCreated()).andExpect(jsonPath("$.fromTerminalId").value(from))
            .andExpect(jsonPath("$.toTerminalId").value(to)).andExpect(jsonPath("$.inTransit").value(true));
        mvc.perform(get("/api/bikes/" + bike).header("Authorization", api.operator()))
            .andExpect(jsonPath("$.state").value("AVAILABLE")).andExpect(jsonPath("$.terminalId").isEmpty());
        api.reserve(api.endUser(), bike, inMinutes(10), inMinutes(40)).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("bike is no longer available"));

        arrival(bike).andExpect(status().isOk()).andExpect(jsonPath("$.inTransit").value(false))
            .andExpect(jsonPath("$.arrivedAt").isNotEmpty());
        mvc.perform(get("/api/bikes/" + bike).header("Authorization", api.operator()))
            .andExpect(jsonPath("$.terminalId").value(to));
        api.reserve(api.endUser(), bike, inMinutes(10), inMinutes(40)).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("A bike in maintenance can be relocated and stays in maintenance")
    void testMaintenance() throws Exception {
        String bike = api.bike(api.terminal(4), "SHORT");

        relocate(bike, api.terminal(4)).andExpect(status().isCreated());
        arrival(bike).andExpect(status().isOk());

        assertThat(api.bikeState(bike)).isEqualTo("MAINTENANCE");
    }

    @Test
    @DisplayName("A reserved bike or one in use cannot be relocated")
    void testOnlyAvailableOrMaintenance() throws Exception {
        String to = api.terminal(4);
        String reserved = api.availableBike(api.terminal(4));
        api.reserve(api.endUser(), reserved, inMinutes(10), inMinutes(40)).andExpect(status().isCreated());
        String ridden = api.availableBike(api.terminal(4));
        api.startRide(api.endUser(), ridden).andExpect(status().isCreated());

        for (String bike : new String[] {reserved, ridden}) {
            relocate(bike, to).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("only AVAILABLE or MAINTENANCE bikes can be relocated"));
        }
    }

    @Test
    @DisplayName("Relocation to a terminal with no free dock is rejected; a bike in transit keeps its dock there")
    void testNoFreeDock() throws Exception {
        String to = api.terminal(2);
        api.bike(to, "SHORT");
        String first = api.bike(api.terminal(4), "SHORT");
        String second = api.bike(api.terminal(4), "SHORT");

        relocate(first, to).andExpect(status().isCreated());

        relocate(second, to).andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("terminal is full"));
    }

    @Test
    @DisplayName("Each relocation is recorded in the bike history, the latest first, with the operator who started it")
    void testHistory() throws Exception {
        String a = api.terminal(4);
        String b = api.terminal(4);
        String bike = api.bike(a, "SHORT");
        relocate(bike, b).andExpect(status().isCreated());
        arrival(bike).andExpect(status().isOk());
        relocate(bike, a).andExpect(status().isCreated());

        mvc.perform(get("/api/bikes/" + bike + "/relocations").header("Authorization", api.operator()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].fromTerminalId").value(b)).andExpect(jsonPath("$[0].toTerminalId").value(a))
            .andExpect(jsonPath("$[0].inTransit").value(true)).andExpect(jsonPath("$[1].fromTerminalId").value(a))
            .andExpect(jsonPath("$[1].inTransit").value(false)).andExpect(jsonPath("$[0].startedBy").value(operator.getId()));
    }

    @Test
    @DisplayName("A bike in transit is not relocated again, nor to its own terminal, and only a bike in transit arrives")
    void testRefusals() throws Exception {
        String from = api.terminal(4);
        String bike = api.bike(from, "SHORT");

        relocate(bike, from).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("the bike is already at that terminal"));
        arrival(bike).andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("the bike is not in transit"));
        relocate(bike, api.terminal(4)).andExpect(status().isCreated());
        relocate(bike, api.terminal(4)).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("the bike is already in transit"));
        mvc.perform(patch("/api/bikes/" + bike + "/activate").header("Authorization", api.operator()))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("the bike is in transit"));
    }

    @Test
    @DisplayName("An inactive target is refused; an unknown bike or terminal is 404; a missing target is 400")
    void testInvalid() throws Exception {
        String bike = api.bike(api.terminal(4), "SHORT");
        String inactive = api.terminal(4);
        mvc.perform(patch("/api/terminals/" + inactive + "/deactivate").header("Authorization", api.operator()))
            .andExpect(status().isOk());

        relocate(bike, inactive).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("terminal is not active"));
        relocate(bike, "no-such-terminal").andExpect(status().isNotFound());
        relocate("no-such-bike", inactive).andExpect(status().isNotFound());
        relocate(bike, " ").andExpect(status().isBadRequest());
        mvc.perform(get("/api/bikes/no-such-bike/relocations").header("Authorization", api.operator()))
            .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Relocating without a token is 401")
    void testAnonymous() throws Exception {
        mvc.perform(post("/api/bikes/b-1/relocations").contentType(MediaType.APPLICATION_JSON)
            .content("{\"toTerminalId\":\"t-1\"}")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("End users, technicians and client managers cannot relocate bikes")
    @EnumSource(value = Role.class, names = {"END_USER", "TECHNICIAN", "CLIENT_MANAGER"})
    void testForbidden(Role role) throws Exception {
        String bike = api.bike(api.terminal(4), "SHORT");

        relocate(bike, api.terminal(4), api.bearer(api.user(role))).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Admins relocate bikes too")
    void testAdmin() throws Exception {
        AppUser admin = api.user(Role.ADMIN);
        String bike = api.bike(api.terminal(4), "SHORT");

        String body = relocate(bike, api.terminal(4), api.bearer(admin)).andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();

        assertThat((String) JsonPath.read(body, "$.startedBy")).isEqualTo(admin.getId());
    }
}
