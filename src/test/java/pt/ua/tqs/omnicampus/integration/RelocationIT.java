package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pt.ua.tqs.omnicampus.integration.ApiFixture.inMinutes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.TelemetryOutcome;
import pt.ua.tqs.omnicampus.domain.TelemetryReading;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;
import pt.ua.tqs.omnicampus.service.TelemetryPort;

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

    @Autowired
    private TelemetryPort telemetry;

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
    @DisplayName("The terminal list, like the details, counts the dock kept for a bike in transit as taken")
    void testListCountsTheKeptDock() throws Exception {
        String to = api.terminal(2);
        api.bike(to, "SHORT");
        String from = api.terminal(4);
        relocate(api.availableBike(from), to).andExpect(status().isCreated());

        assertThat(listed(to, "freeDocks")).isZero();
        assertThat(listed(to, "availableBikes")).isZero();
        assertThat(listed(from, "freeDocks")).isEqualTo(4);
        mvc.perform(get("/api/terminals/" + to).header("Authorization", api.operator()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.freeDocks").value(0));
    }

    private int listed(String terminal, String field) throws Exception {
        String body = mvc.perform(get("/api/terminals").header("Authorization", api.operator()))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.<List<Integer>>read(body, "$[?(@.id == '" + terminal + "')]." + field).getFirst();
    }

    @Test
    @DisplayName("A bike in transit that still reports the terminal it left is not docked there again")
    void testTelemetryInTransit() throws Exception {
        String from = api.terminal(1);
        String to = api.terminal(1);
        String bike = api.availableBike(from);
        relocate(bike, to).andExpect(status().isCreated());
        // The freed dock is taken by another bike.
        api.bike(from, "SHORT");

        report(bike, from, 71);

        mvc.perform(get("/api/bikes/" + bike).header("Authorization", api.operator()))
            .andExpect(jsonPath("$.terminalId").isEmpty()).andExpect(jsonPath("$.batteryPct").value(71));
        assertThat(listed(from, "freeDocks")).isZero();
        assertThat(listed(to, "freeDocks")).isZero();

        arrival(bike).andExpect(status().isOk());
        report(bike, to, 72);
        mvc.perform(get("/api/bikes/" + bike).header("Authorization", api.operator()))
            .andExpect(jsonPath("$.terminalId").value(to)).andExpect(jsonPath("$.batteryPct").value(72));
    }

    private void report(String bike, String terminal, int battery) {
        String frame = jdbc.queryForObject("SELECT frame_number FROM bikes WHERE id = ?", String.class, bike);
        assertThat(telemetry.accept(new TelemetryReading(frame, Instant.now().plusSeconds(battery - 70L), battery, true,
            40.63, -8.65, terminal, true))).isEqualTo(TelemetryOutcome.APPLIED);
    }

    /** Starts every relocation at the same time, one request each, and returns the response statuses. */
    private List<Integer> concurrently(List<Callable<ResultActions>> requests) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(requests.size());
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (Callable<ResultActions> request : requests) {
                results.add(pool.submit(() -> {
                    start.await();
                    return request.call().andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }
            return statuses;
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("Concurrent relocations to the last free dock: exactly one wins, the others get 409")
    void testConcurrentRelocationsToTheLastDock() throws Exception {
        String to = api.terminal(1);
        List<Callable<ResultActions>> requests = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            String bike = api.bike(api.terminal(1), "SHORT");
            requests.add(() -> relocate(bike, to));
        }

        assertThat(concurrently(requests)).containsOnly(201, 409).containsOnlyOnce(201);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bikes WHERE relocating_to_terminal_id = ?", Integer.class,
            to)).isEqualTo(1);
    }

    @Test
    @DisplayName("Concurrent relocations of one bike: exactly one starts, the others get 409")
    void testConcurrentRelocationsOfOneBike() throws Exception {
        String bike = api.bike(api.terminal(1), "SHORT");
        List<Callable<ResultActions>> requests = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            String to = api.terminal(1);
            requests.add(() -> relocate(bike, to));
        }

        assertThat(concurrently(requests)).containsOnly(201, 409).containsOnlyOnce(201);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bike_relocations WHERE bike_id = ?", Integer.class, bike))
            .isEqualTo(1);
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
    @DisplayName("Relocating, confirming an arrival or reading the history without a token is 401")
    void testAnonymous() throws Exception {
        mvc.perform(patch("/api/bikes/b-1/arrival")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/bikes/b-1/relocations")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/bikes/b-1/relocations").contentType(MediaType.APPLICATION_JSON)
            .content("{\"toTerminalId\":\"t-1\"}")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("End users, technicians and client managers cannot relocate bikes, confirm arrivals or read the history")
    @EnumSource(value = Role.class, names = {"END_USER", "TECHNICIAN", "CLIENT_MANAGER"})
    void testForbidden(Role role) throws Exception {
        String bike = api.bike(api.terminal(4), "SHORT");

        String token = api.bearer(api.user(role));

        relocate(bike, api.terminal(4), token).andExpect(status().isForbidden());
        mvc.perform(patch("/api/bikes/" + bike + "/arrival").header("Authorization", token))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/bikes/" + bike + "/relocations").header("Authorization", token))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Admins relocate bikes too")
    void testAdmin() throws Exception {
        AppUser admin = api.user(Role.ADMIN);
        String bike = api.bike(api.terminal(4), "SHORT");

        String body = relocate(bike, api.terminal(4), api.bearer(admin)).andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();

        assertThat((String) JsonPath.read(body, "$.startedBy")).isEqualTo(admin.getId());
        mvc.perform(patch("/api/bikes/" + bike + "/arrival").header("Authorization", api.bearer(admin)))
            .andExpect(status().isOk());
        mvc.perform(get("/api/bikes/" + bike + "/relocations").header("Authorization", api.bearer(admin)))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("The bikes in transit are listed, the longest on their way first, until their arrival is confirmed")
    void testInTransitList() throws Exception {
        String to = api.terminal(4);
        String first = api.availableBike(api.terminal(4));
        String second = api.availableBike(api.terminal(4));
        relocate(first, to).andExpect(status().isCreated());
        relocate(second, to).andExpect(status().isCreated());

        // Other classes may leave bikes in transit in the shared database, so only those to this terminal count.
        String mine = "$[?(@.toTerminalId == '%s')].bikeId".formatted(to);
        assertThat(JsonPath.<List<String>>read(inTransit(), mine)).containsExactly(first, second);
        String frame = jdbc.queryForObject("SELECT frame_number FROM bikes WHERE id = ?", String.class, first);
        assertThat(JsonPath.<List<String>>read(inTransit(), "$[?(@.bikeId == '%s')].frameNumber".formatted(first)))
            .containsExactly(frame);

        arrival(first).andExpect(status().isOk());

        assertThat(JsonPath.<List<String>>read(inTransit(), mine)).containsExactly(second);
    }

    private String inTransit() throws Exception {
        return mvc.perform(get("/api/bikes/in-transit").header("Authorization", api.bearer(operator)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("Only operators and admins list the bikes in transit")
    @CsvSource({"OPERATOR, 200", "ADMIN, 200", "END_USER, 403", "TECHNICIAN, 403", "CLIENT_MANAGER, 403"})
    void testInTransitAccess(Role role, int expected) throws Exception {
        mvc.perform(get("/api/bikes/in-transit").header("Authorization", api.bearer(api.user(role))))
            .andExpect(status().is(expected));
        mvc.perform(get("/api/bikes/in-transit")).andExpect(status().isUnauthorized());
    }
}
