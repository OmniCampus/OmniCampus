package pt.ua.tqs.omnicampus.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** The end user's dashboard (SCRUM-68) through the API, against PostgreSQL: only the caller's own data. */
class ActivityIT extends AbstractOmniCampusIT {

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

    @Test
    @DisplayName("A new end user has an empty dashboard")
    void testEmpty() throws Exception {
        mvc.perform(get("/api/me/activity").header("Authorization", api.bearer(api.endUser())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.current").isEmpty())
            .andExpect(jsonPath("$.plan").isEmpty())
            .andExpect(jsonPath("$.waitingRequest").isEmpty())
            .andExpect(jsonPath("$.pastRides.length()").value(0))
            .andExpect(jsonPath("$.money.length()").value(0));
    }

    @Test
    @DisplayName("A ride in progress is the current use, and another user's ride never shows")
    void testRideInProgressOnlyMine() throws Exception {
        AppUser rider = api.endUser();
        String bike = api.availableBike();
        api.startRide(rider, bike).andExpect(status().isCreated());
        AppUser other = api.endUser();
        api.startRide(other, api.availableBike()).andExpect(status().isCreated());

        mvc.perform(get("/api/me/activity").header("Authorization", api.bearer(rider)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.current.kind").value("RIDE"))
            .andExpect(jsonPath("$.current.bikeId").value(bike))
            .andExpect(jsonPath("$.current.minutesLeft").isNumber());
    }

    @Test
    @DisplayName("Without a token the dashboard is 401")
    void testAnonymous() throws Exception {
        mvc.perform(get("/api/me/activity")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("The dashboard is the end user's own: any other role is 403")
    @EnumSource(value = Role.class, names = "END_USER", mode = EnumSource.Mode.EXCLUDE)
    void testOtherRoles(Role role) throws Exception {
        mvc.perform(get("/api/me/activity").header("Authorization", api.bearer(api.user(role))))
            .andExpect(status().isForbidden());
    }
}
