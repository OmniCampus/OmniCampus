package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** The waiting list (SCRUM-54): positions, one request per user (BR-12) and unpaid fines (BR-23). */
class WaitingListIT extends AbstractOmniCampusIT {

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

    private long position(AppUser applicant) throws Exception {
        return ((Number) JsonPath.read(api.subscribe(applicant, "SEMESTER", "ADAPTED_BIKE")
            .andExpect(jsonPath("$.outcome").value("WAITING"))
            .andReturn().getResponse().getContentAsString(), "$.waitingRequest.position")).longValue();
    }

    @Test
    @DisplayName("Anonymous requests for the waiting list get 401")
    void testAnonymous() throws Exception {
        mvc.perform(get("/api/waiting-list-requests")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Each request waits behind those made before it for the same bike type, and only its user sees it")
    void testPositions() throws Exception {
        api.noFreePlanBike("ADAPTED_BIKE");
        AppUser first = api.endUser();
        AppUser second = api.endUser();

        long ahead = position(first);
        long behind = position(second);

        assertThat(behind).isEqualTo(ahead + 1);
        mvc.perform(get("/api/waiting-list-requests").header("Authorization", api.bearer(first)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].position").value(ahead))
            .andExpect(jsonPath("$[0].status").value("WAITING"));
        mvc.perform(get("/api/waiting-list-requests").header("Authorization", api.bearer(api.endUser())))
            .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("A user with an unpaid fine cannot ask for a plan or join the list (BR-23)")
    void testUnpaidFine() throws Exception {
        AppUser rider = api.endUser();
        String ride = api.rideOf(rider);
        jdbc.update("UPDATE rides SET started_at = now() - interval '3 hours', due_at = now() - interval '1 hour'"
            + " WHERE id = ?", ride);
        api.endRide(rider, ride, api.terminal(5)).andExpect(status().isOk());
        api.freePlanBike("E_BIKE");

        api.subscribe(rider, "MONTH", "E_BIKE")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("unpaid fines"));
        api.noFreePlanBike("ADAPTED_BIKE");
        api.subscribe(rider, "MONTH", "ADAPTED_BIKE")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("unpaid fines"));
    }
}
