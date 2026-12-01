package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** Ending rides at a terminal (SCRUM-47) and the overtime fine (BR-19), against PostgreSQL. */
class RideEndIT extends AbstractOmniCampusIT {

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
    @DisplayName("Anonymous requests to end a ride or list fines get 401")
    void testAnonymous() throws Exception {
        mvc.perform(patch("/api/rides/r").contentType(MediaType.APPLICATION_JSON).content("{\"terminalId\":\"t\"}"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/fines")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Only end users end rides (BR-02)")
    @EnumSource(value = Role.class, names = "END_USER", mode = EnumSource.Mode.EXCLUDE)
    void testOtherRolesForbidden(Role role) throws Exception {
        String ride = api.rideOf(api.endUser());

        api.endRide(api.user(role), ride, api.terminal(5)).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Another end user cannot end my ride (BR-02)")
    void testAnotherUsersRide() throws Exception {
        String ride = api.rideOf(api.endUser());

        api.endRide(api.endUser(), ride, api.terminal(5))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.detail").value("cannot access another user's ride"));
    }

    @Test
    @DisplayName("Ending my ride in time docks the bike AVAILABLE at the terminal, with no overtime and no fine")
    void testEndInTime() throws Exception {
        AppUser rider = api.endUser();
        String ride = api.rideOf(rider);
        String engineering = api.terminal(5);

        api.endRide(rider, ride, engineering)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ENDED"))
            .andExpect(jsonPath("$.toTerminalId").value(engineering))
            .andExpect(jsonPath("$.durationMinutes").value(0))
            .andExpect(jsonPath("$.overtimeMinutes").value(0))
            .andExpect(jsonPath("$.endedAt").isNotEmpty());

        String bike = jdbc.queryForObject("SELECT bike_id FROM rides WHERE id = ?", String.class, ride);
        mvc.perform(get("/api/bikes/" + bike).header("Authorization", api.operator()))
            .andExpect(jsonPath("$.state").value("AVAILABLE"))
            .andExpect(jsonPath("$.terminalId").value(engineering));
        mvc.perform(get("/api/fines").header("Authorization", api.bearer(rider)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("A ride ended 31 minutes late has 31 minutes of overtime and an unpaid fine of 1.50 EUR (BR-19)")
    void testOvertimeFine() throws Exception {
        AppUser rider = api.endUser();
        String ride = api.rideOf(rider);
        jdbc.update("UPDATE rides SET started_at = now() - interval '151 minutes', due_at = now() - interval '31 minutes'"
            + " WHERE id = ?", ride);

        api.endRide(rider, ride, api.terminal(5))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.overtimeMinutes").value(31));

        mvc.perform(get("/api/fines").header("Authorization", api.bearer(rider)))
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].type").value("OVERTIME"))
            .andExpect(jsonPath("$[0].amount").value(1.50))
            .andExpect(jsonPath("$[0].status").value("UNPAID"))
            .andExpect(jsonPath("$[0].rideId").value(ride));
        mvc.perform(get("/api/fines").header("Authorization", api.bearer(api.endUser())))
            .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("A full terminal refuses the bike with the nearest terminals with free docks; the ride goes on (BR-05)")
    void testFullTerminal() throws Exception {
        AppUser rider = api.endUser();
        String ride = api.rideOf(rider);
        String full = api.terminal(1);
        api.availableBike(full);

        api.endRide(rider, ride, full)
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("terminal is full"))
            .andExpect(jsonPath("$.nearestTerminals.length()").value(3))
            .andExpect(jsonPath("$.nearestTerminals[*].freeDocks", everyItem(greaterThan(0))))
            .andExpect(jsonPath("$.nearestTerminals[*].id", not(hasItem(full))));
        mvc.perform(get("/api/rides").header("Authorization", api.bearer(rider)))
            .andExpect(jsonPath("$[0].status").value("IN_PROGRESS"));
    }

    @Test
    @DisplayName("Rides end only once, at an active and known terminal")
    void testRejections() throws Exception {
        AppUser rider = api.endUser();
        String ride = api.rideOf(rider);
        String closed = api.terminal(5);
        jdbc.update("UPDATE terminals SET active = false WHERE id = ?", closed);

        api.endRide(rider, ride, closed).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("terminal is not active"));
        api.endRide(rider, ride, "no-such-terminal").andExpect(status().isNotFound());
        api.endRide(rider, "no-such-ride", api.terminal(5)).andExpect(status().isNotFound())
            .andExpect(jsonPath("$.detail").value("ride not found"));
        mvc.perform(patch("/api/rides/" + ride).header("Authorization", api.bearer(rider))
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest());
        api.endRide(rider, ride, api.terminal(5)).andExpect(status().isOk());
        api.endRide(rider, ride, api.terminal(5)).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("ride already ended"));
    }

    @Test
    @DisplayName("Two riders ending at a terminal with one free dock: only one bike is docked (BR-05)")
    void testConcurrentLastDock() throws Exception {
        AppUser first = api.endUser();
        AppUser second = api.endUser();
        String firstRide = api.rideOf(first);
        String secondRide = api.rideOf(second);
        String terminal = api.terminal(1);
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Integer> one = pool.submit(() -> {
                start.await();
                return api.endRide(first, firstRide, terminal).andReturn().getResponse().getStatus();
            });
            Future<Integer> two = pool.submit(() -> {
                start.await();
                return api.endRide(second, secondRide, terminal).andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertThat(List.of(one.get(), two.get())).containsExactlyInAnyOrder(200, 409);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bikes WHERE terminal_id = ?", Long.class, terminal))
            .isEqualTo(1);
    }
}
