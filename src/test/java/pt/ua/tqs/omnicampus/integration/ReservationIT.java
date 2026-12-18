package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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

/** The reservation API (SCRUM-45) against PostgreSQL, including concurrent requests (BR-07, BR-08, SLO4). */
class ReservationIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private String bearer(String email, Role role) {
        return "Bearer " + tokenProvider.generateToken(email, role);
    }

    private String operator() {
        return bearer("operator@uvs.example", Role.OPERATOR);
    }

    private AppUser endUser() {
        String email = unique("rider").toLowerCase() + "@uvs.example";
        return users.save(new AppUser(UUID.randomUUID().toString(), email, "hash", "Rider", Role.END_USER));
    }

    /** A terminal and a bike made AVAILABLE with fresh telemetry and a charged battery (lifecycle commands: SCRUM-72). */
    private String availableBike() throws Exception {
        String terminal = JsonPath.read(mvc.perform(post("/api/terminals").header("Authorization", operator())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"%s\",\"docks\":10,\"latitude\":40.63,\"longitude\":-8.65}".formatted(unique("T"))))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        String bike = JsonPath.read(mvc.perform(post("/api/bikes").header("Authorization", operator())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"frameNumber\":\"%s\",\"type\":\"E_BIKE\",\"usage\":\"SHORT\",\"terminalId\":\"%s\"}"
                    .formatted(unique("RES"), terminal)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        jdbc.update("UPDATE bikes SET state = 'AVAILABLE', last_telemetry_at = now(), battery_pct = 80 WHERE id = ?", bike);
        return bike;
    }

    private static String body(String bikeId, Instant start, Instant end) {
        return "{\"bikeId\":\"%s\",\"start\":\"%s\",\"end\":\"%s\"}".formatted(bikeId, start, end);
    }

    private static Instant inMinutes(long minutes) {
        return Instant.now().truncatedTo(ChronoUnit.MINUTES).plus(Duration.ofMinutes(minutes));
    }

    private ResultActions reserve(AppUser user, String body) throws Exception {
        return mvc.perform(post("/api/reservations").header("Authorization", bearer(user.getEmail(), Role.END_USER))
            .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    @DisplayName("An end user reserves an available bike: 201, the bike becomes RESERVED and the reservation is listed")
    void testReserveAndList() throws Exception {
        AppUser rider = endUser();
        String bike = availableBike();
        Instant start = inMinutes(60);
        Instant end = start.plus(Duration.ofMinutes(120));

        reserve(rider, body(bike, start, end))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("CONFIRMED"))
            .andExpect(jsonPath("$.bikeId").value(bike))
            .andExpect(jsonPath("$.start").value(start.toString()))
            .andExpect(jsonPath("$.end").value(end.toString()));

        mvc.perform(get("/api/bikes/" + bike).header("Authorization", operator()))
            .andExpect(jsonPath("$.state").value("RESERVED"));
        mvc.perform(get("/api/reservations").header("Authorization", bearer(rider.getEmail(), Role.END_USER)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].bikeId").value(bike))
            .andExpect(jsonPath("$[0].status").value("CONFIRMED"));
        AppUser admin = users.save(new AppUser(UUID.randomUUID().toString(),
            unique("admin").toLowerCase() + "@uvs.example", "hash", "Admin", Role.ADMIN));
        mvc.perform(get("/api/reservations").param("userId", rider.getId())
                .header("Authorization", bearer(admin.getEmail(), Role.ADMIN)))
            .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    @DisplayName("Rules of BR-06 and BR-07 are 409 Problem Details with the message of the acceptance criteria")
    void testBusinessRuleRejections() throws Exception {
        AppUser rider = endUser();
        String bike = availableBike();

        reserve(rider, body(bike, inMinutes(10), inMinutes(10 + 121)))
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("maximum duration exceeded"));
        reserve(rider, body(bike, inMinutes(-60), inMinutes(10)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("reservation cannot start in the past"));
        reserve(rider, body(bike, inMinutes(10), inMinutes(130))).andExpect(status().isCreated());
        reserve(rider, body(availableBike(), inMinutes(10), inMinutes(40)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("user already has an active reservation or ride"));
    }

    @Test
    @DisplayName("A reserved bike cannot be reserved again (BR-08)")
    void testReservedBikeRejected() throws Exception {
        String bike = availableBike();
        reserve(endUser(), body(bike, inMinutes(10), inMinutes(40))).andExpect(status().isCreated());

        reserve(endUser(), body(bike, inMinutes(10), inMinutes(40)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("bike is no longer available"));
    }

    @Test
    @DisplayName("Invalid input is a 400 and an unknown bike a 404")
    void testInvalidInputAndUnknownBike() throws Exception {
        AppUser rider = endUser();
        String bike = availableBike();

        reserve(rider, body(bike, inMinutes(60), inMinutes(30))).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("end must be after start"));
        reserve(rider, "{\"bikeId\":\"" + bike + "\"}").andExpect(status().isBadRequest());
        reserve(rider, body(bike, inMinutes(60), inMinutes(60))).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("end must be after start"));
        reserve(rider, body("no-such-bike", inMinutes(10), inMinutes(40)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.detail").value("bike not found"));
    }

    @Test
    @DisplayName("Anonymous requests to reserve get 401")
    void testAnonymous() throws Exception {
        mvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                .content(body("b", inMinutes(10), inMinutes(40))))
            .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Only end users reserve bikes (BR-02)")
    @EnumSource(value = Role.class, names = "END_USER", mode = EnumSource.Mode.EXCLUDE)
    void testOtherRolesForbidden(Role role) throws Exception {
        mvc.perform(post("/api/reservations").header("Authorization", bearer("staff@uvs.example", role))
                .contentType(MediaType.APPLICATION_JSON).content(body(availableBike(), inMinutes(10), inMinutes(40))))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("When 20 users reserve the same bike at once, exactly one reservation is confirmed (BR-08, SLO4)")
    void testConcurrentReservations() throws Exception {
        String bike = availableBike();
        List<AppUser> riders = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            riders.add(endUser());
        }
        String request = body(bike, inMinutes(30), inMinutes(90));
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();

        try (ExecutorService pool = Executors.newFixedThreadPool(riders.size())) {
            for (AppUser rider : riders) {
                results.add(pool.submit(() -> {
                    start.await();
                    return reserve(rider, request).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }

            assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
            assertThat(statuses).filteredOn(s -> s == 409).hasSize(19);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations WHERE bike_id = ? AND status = 'CONFIRMED'",
            Long.class, bike)).isEqualTo(1);
    }

    @Test
    @DisplayName("Two simultaneous requests of the same user for two bikes confirm only one (BR-07)")
    void testConcurrentSameUser() throws Exception {
        AppUser rider = endUser();
        List<String> bikes = List.of(availableBike(), availableBike());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            for (String bike : bikes) {
                results.add(pool.submit(() -> {
                    start.await();
                    return reserve(rider, body(bike, inMinutes(30), inMinutes(60))).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            assertThat(List.of(results.get(0).get(), results.get(1).get())).containsExactlyInAnyOrder(201, 409);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations WHERE user_id = ? AND status = 'CONFIRMED'",
            Long.class, rider.getId())).isEqualTo(1);
    }
}
