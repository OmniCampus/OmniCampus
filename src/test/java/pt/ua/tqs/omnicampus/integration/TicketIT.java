package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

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

/** Opening maintenance tickets (SCRUM-76): SLA deadlines (BR-29) and bikes leaving service (BR-26). */
class TicketIT extends AbstractOmniCampusIT {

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

    private ResultActions open(String bearer, String bikeId, String severity) throws Exception {
        return mvc.perform(post("/api/tickets").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
            .content("{\"bikeId\":\"%s\",\"severity\":\"%s\",\"description\":\"brakes\"}".formatted(bikeId, severity)));
    }

    @Test
    @DisplayName("Anonymous requests to open a ticket get 401")
    void testAnonymous() throws Exception {
        mvc.perform(post("/api/tickets").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("End users, client managers and technicians cannot open tickets")
    @EnumSource(value = Role.class, names = {"END_USER", "CLIENT_MANAGER", "TECHNICIAN"})
    void testForbiddenRoles(Role role) throws Exception {
        String bike = api.availableBike();

        open(api.bearer(api.user(role)), bike, "HIGH").andExpect(status().isForbidden());
        assertThat(api.bikeState(bike)).isEqualTo("AVAILABLE");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Operators and admins open a ticket: due by the SLA of its severity, and the bike leaves service")
    @EnumSource(value = Role.class, names = {"OPERATOR", "ADMIN"})
    void testOpen(Role role) throws Exception {
        String bike = api.availableBike();
        Instant before = Instant.now();

        String json = open(api.bearer(api.user(role)), bike, "HIGH")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("OPEN"))
            .andExpect(jsonPath("$.severity").value("HIGH"))
            .andExpect(jsonPath("$.bikeId").value(bike))
            .andReturn().getResponse().getContentAsString();

        Instant openedAt = Instant.parse(JsonPath.read(json, "$.openedAt"));
        assertThat(openedAt).isBetween(before.minusSeconds(1), Instant.now());
        assertThat(Instant.parse(JsonPath.<String>read(json, "$.deadline"))).isEqualTo(openedAt.plus(Duration.ofHours(8)));
        assertThat(api.bikeState(bike)).isEqualTo("MAINTENANCE");
    }

    @Test
    @DisplayName("A bike in use leaves service when its ride ends, at the terminal where it is docked")
    void testBikeInUse() throws Exception {
        AppUser rider = api.endUser();
        String bike = api.availableBike();
        String ride = ApiFixture.id(api.startRide(rider, bike));

        open(api.operator(), bike, "NORMAL").andExpect(status().isCreated());
        assertThat(api.bikeState(bike)).isEqualTo("IN_USE");

        api.endRide(rider, ride, api.terminal(5)).andExpect(status().isOk());
        assertThat(api.bikeState(bike)).isEqualTo("MAINTENANCE");
    }

    @Test
    @DisplayName("A retired bike gets no ticket, an unknown bike is a 404 and an unknown severity a 400")
    void testRejections() throws Exception {
        String retired = api.bike(api.terminal(5), "SHORT");
        jdbc.update("UPDATE bikes SET state = 'RETIRED', terminal_id = NULL WHERE id = ?", retired);

        open(api.operator(), retired, "HIGH").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("bike is retired"));
        open(api.operator(), "no-such-bike", "HIGH").andExpect(status().isNotFound());
        open(api.operator(), api.availableBike(), "URGENT").andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM maintenance_tickets WHERE bike_id = ?", Long.class,
            retired)).isZero();
    }

    @Test
    @DisplayName("A reserved bike with an open ticket cannot be ridden by the holder of the reservation (BR-26)")
    void testReservedBike() throws Exception {
        AppUser rider = api.endUser();
        String bike = api.availableBike();
        api.reserve(rider, bike, ApiFixture.inMinutes(0), ApiFixture.inMinutes(60)).andExpect(status().isCreated());

        open(api.operator(), bike, "HIGH").andExpect(status().isCreated());

        api.startRide(rider, bike)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("bike has an open ticket"));
        assertThat(api.bikeState(bike)).isEqualTo("RESERVED");
    }
}
