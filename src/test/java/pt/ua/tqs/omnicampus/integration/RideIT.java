package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pt.ua.tqs.omnicampus.integration.ApiFixture.inMinutes;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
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
import pt.ua.tqs.omnicampus.domain.TelemetryOutcome;
import pt.ua.tqs.omnicampus.domain.TelemetryReading;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;
import pt.ua.tqs.omnicampus.service.TelemetryPort;

/** Starting rides (SCRUM-46) against PostgreSQL, including concurrent requests (BR-07, BR-08). */
class RideIT extends AbstractOmniCampusIT {

    private static final String ACTIVE = "user already has an active reservation or ride";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TelemetryPort telemetry;

    private ApiFixture api;

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
    }

    @Test
    @DisplayName("Anonymous requests to start or list rides get 401")
    void testAnonymous() throws Exception {
        mvc.perform(post("/api/rides").contentType(MediaType.APPLICATION_JSON).content("{\"bikeId\":\"b\"}"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/rides")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Only end users start rides (BR-02)")
    @EnumSource(value = Role.class, names = "END_USER", mode = EnumSource.Mode.EXCLUDE)
    void testOtherRolesForbidden(Role role) throws Exception {
        String bike = api.availableBike();

        api.startRide(api.user(role), bike).andExpect(status().isForbidden());
        assertThat(api.bikeState(bike)).isEqualTo("AVAILABLE");
    }

    @Test
    @DisplayName("An immediate use takes the bike out of its dock, IN_USE, and the ride is listed for its rider only")
    void testImmediateUse() throws Exception {
        String terminal = api.terminal(10);
        String bike = api.availableBike(terminal);
        AppUser rider = api.endUser();

        api.startRide(rider, bike)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
            .andExpect(jsonPath("$.bikeId").value(bike))
            .andExpect(jsonPath("$.fromTerminalId").value(terminal))
            .andExpect(jsonPath("$.reservationId").doesNotExist());

        mvc.perform(get("/api/bikes/" + bike).header("Authorization", api.operator()))
            .andExpect(jsonPath("$.state").value("IN_USE"))
            .andExpect(jsonPath("$.terminalId").doesNotExist());
        mvc.perform(get("/api/rides").header("Authorization", api.bearer(rider)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].bikeId").value(bike));
        mvc.perform(get("/api/rides").header("Authorization", api.bearer(api.endUser())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("Telemetry of a bike in use never docks it at a terminal while the ride is in progress")
    void testTelemetryDoesNotDockBikeInUse() throws Exception {
        String from = api.terminal(10);
        String other = api.terminal(10);
        String bike = api.availableBike(from);
        AppUser rider = api.endUser();
        api.startRide(rider, bike).andExpect(status().isCreated());

        assertThat(telemetry.accept(new TelemetryReading(api.frameOf(bike), Instant.now().plusSeconds(2), 80, true,
            40.63, -8.65, other, true))).isEqualTo(TelemetryOutcome.APPLIED);

        mvc.perform(get("/api/bikes/" + bike).header("Authorization", api.operator()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("IN_USE"))
            .andExpect(jsonPath("$.terminalId").doesNotExist());
        mvc.perform(get("/api/terminals/" + other).header("Authorization", api.operator()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.freeDocks").value(10))
            .andExpect(jsonPath("$.bikes.length()").value(0));
    }

    @Test
    @DisplayName("Telemetry of a reserved bike keeps it at the terminal where its holder reserved it")
    void testTelemetryDoesNotMoveReservedBike() throws Exception {
        String terminal = api.terminal(10);
        String bike = api.availableBike(terminal);
        AppUser rider = api.endUser();
        api.reserve(rider, bike, inMinutes(0), inMinutes(60)).andExpect(status().isCreated());

        assertThat(telemetry.accept(new TelemetryReading(api.frameOf(bike), Instant.now().plusSeconds(2), 80, false,
            40.63, -8.65, null, false))).isEqualTo(TelemetryOutcome.APPLIED);

        mvc.perform(get("/api/bikes/" + bike).header("Authorization", api.operator()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("RESERVED"))
            .andExpect(jsonPath("$.terminalId").value(terminal));
        api.startRide(rider, bike).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Starting the bike I reserved starts the reservation; the ride is due at the end of the period")
    void testReservedRide() throws Exception {
        String bike = api.availableBike();
        AppUser rider = api.endUser();
        Instant start = inMinutes(0);
        api.reserve(rider, bike, start, start.plus(Duration.ofMinutes(90))).andExpect(status().isCreated());

        api.startRide(rider, bike)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.reservationId").isNotEmpty())
            .andExpect(jsonPath("$.dueAt").value(start.plus(Duration.ofMinutes(90)).toString()));

        assertThat(api.bikeState(bike)).isEqualTo("IN_USE");
        mvc.perform(get("/api/reservations").header("Authorization", api.bearer(rider)))
            .andExpect(jsonPath("$[0].status").value("STARTED"));
    }

    @Test
    @DisplayName("A reservation cannot be ridden before its period starts")
    void testReservationNotStartedYet() throws Exception {
        String bike = api.availableBike();
        AppUser rider = api.endUser();
        api.reserve(rider, bike, inMinutes(30), inMinutes(90)).andExpect(status().isCreated());

        api.startRide(rider, bike)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("reservation has not started yet"));
        assertThat(api.bikeState(bike)).isEqualTo("RESERVED");
    }

    @Test
    @DisplayName("A bike reserved by someone else cannot be ridden (BR-08)")
    void testReservedBySomeoneElse() throws Exception {
        String bike = api.availableBike();
        api.reserve(api.endUser(), bike, inMinutes(0), inMinutes(60)).andExpect(status().isCreated());

        api.startRide(api.endUser(), bike)
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("bike is no longer available"));
    }

    @Test
    @DisplayName("A rider can neither reserve nor start another ride while riding (BR-07)")
    void testOneRideAtATime() throws Exception {
        AppUser rider = api.endUser();
        api.startRide(rider, api.availableBike()).andExpect(status().isCreated());

        api.startRide(rider, api.availableBike())
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value(ACTIVE));
        api.reserve(rider, api.availableBike(), inMinutes(10), inMinutes(40))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value(ACTIVE));
    }

    @Test
    @DisplayName("A user with a reservation cannot start an immediate use of another bike (BR-07)")
    void testReservationBlocksOtherBike() throws Exception {
        AppUser rider = api.endUser();
        api.reserve(rider, api.availableBike(), inMinutes(10), inMinutes(40)).andExpect(status().isCreated());
        String other = api.availableBike();

        api.startRide(rider, other).andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value(ACTIVE));
        assertThat(api.bikeState(other)).isEqualTo("AVAILABLE");
    }

    @Test
    @DisplayName("Invalid input is a 400 and an unknown bike a 404")
    void testInvalidInput() throws Exception {
        AppUser rider = api.endUser();
        mvc.perform(post("/api/rides").header("Authorization", api.bearer(rider))
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest());
        api.startRide(rider, "no-such-bike")
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.detail").value("bike not found"));
    }

    @Test
    @DisplayName("When 10 users start the same bike at once, exactly one ride starts (BR-08)")
    void testConcurrentStarts() throws Exception {
        String bike = api.availableBike();
        List<AppUser> riders = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            riders.add(api.endUser());
        }
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();

        try (ExecutorService pool = Executors.newFixedThreadPool(riders.size())) {
            for (AppUser rider : riders) {
                results.add(pool.submit(() -> {
                    start.await();
                    return api.startRide(rider, bike).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }
            assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
            assertThat(statuses).filteredOn(s -> s == 409).hasSize(9);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rides WHERE bike_id = ? AND status = 'IN_PROGRESS'",
            Long.class, bike)).isEqualTo(1);
    }

    @Test
    @DisplayName("A reservation and a ride requested at once by the same user: only one succeeds (BR-07)")
    void testConcurrentReservationAndRide() throws Exception {
        AppUser rider = api.endUser();
        String toReserve = api.availableBike();
        String toRide = api.availableBike();
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Integer> reservation = pool.submit(() -> {
                start.await();
                return api.reserve(rider, toReserve, inMinutes(10), inMinutes(40)).andReturn().getResponse().getStatus();
            });
            Future<Integer> ride = pool.submit(() -> {
                start.await();
                return api.startRide(rider, toRide).andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertThat(List.of(reservation.get(), ride.get())).containsExactlyInAnyOrder(201, 409);
        }
    }
}
