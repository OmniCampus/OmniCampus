package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** SCRUM-75, BR-29: an end user reports a problem with a bike, and sees the status of their reports. */
class ProblemReportIT extends AbstractOmniCampusIT {

    private static final String REPORTS = "/api/me/problem-reports";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    private ApiFixture api;
    private AppUser rider;
    private String bike;

    @BeforeEach
    void setUp() throws Exception {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
        rider = api.endUser();
        bike = api.availableBike();
    }

    private ResultActions report(AppUser user, String bikeId, String category) throws Exception {
        return mvc.perform(post(REPORTS).header("Authorization", api.bearer(user))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"bikeId\":\"%s\",\"category\":\"%s\",\"description\":\"squeaks\"}".formatted(bikeId, category)));
    }

    @Test
    @DisplayName("A brakes report opens a HIGH ticket, due in 8 hours, and the available bike leaves service: 201")
    void testSafetyReport() throws Exception {
        String body = report(rider, bike, "BRAKES").andExpect(status().isCreated())
            .andExpect(jsonPath("$.bikeId").value(bike)).andExpect(jsonPath("$.category").value("BRAKES"))
            .andExpect(jsonPath("$.frameNumber").value(api.frameOf(bike)))
            .andExpect(jsonPath("$.severity").value("HIGH")).andExpect(jsonPath("$.status").value("OPEN"))
            .andExpect(jsonPath("$.description").value("squeaks"))
            .andReturn().getResponse().getContentAsString();

        String ticket = JsonPath.read(body, "$.ticketId");
        mvc.perform(get("/api/tickets/" + ticket).header("Authorization", api.operator()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.severity").value("HIGH"))
            .andExpect(jsonPath("$.bikeId").value(bike));
        assertThat(api.bikeState(bike)).isEqualTo("MAINTENANCE");
    }

    @Test
    @DisplayName("A tyre report opens a NORMAL ticket; the bike stays in service, also once the ticket is closed")
    void testOtherReport() throws Exception {
        String ticket = JsonPath.read(report(rider, bike, "TYRE").andExpect(status().isCreated())
            .andExpect(jsonPath("$.severity").value("NORMAL")).andReturn().getResponse().getContentAsString(),
            "$.ticketId");
        assertThat(api.bikeState(bike)).isEqualTo("AVAILABLE");

        AppUser technician = api.user(Role.TECHNICIAN);
        mvc.perform(patch("/api/tickets/" + ticket + "/assignee").header("Authorization", api.operator())
                .contentType(MediaType.APPLICATION_JSON).content("{\"technicianId\":\"%s\"}".formatted(technician.getId())))
            .andExpect(status().isOk());
        mvc.perform(patch("/api/tickets/" + ticket + "/close").header("Authorization", api.bearer(technician))
                .contentType(MediaType.APPLICATION_JSON).content("{\"resolution\":\"tyre pumped\"}"))
            .andExpect(status().isOk());

        assertThat(api.bikeState(bike)).isEqualTo("AVAILABLE");
    }

    @Test
    @DisplayName("I see my reports with the status of their tickets, and never another user's")
    void testMine() throws Exception {
        report(rider, bike, "LIGHTS").andExpect(status().isCreated());
        report(api.endUser(), api.availableBike(), "OTHER").andExpect(status().isCreated());

        String body = mvc.perform(get(REPORTS).header("Authorization", api.bearer(rider)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        List<String> categories = JsonPath.read(body, "$[*].category");
        List<String> statuses = JsonPath.read(body, "$[*].status");
        assertThat(JsonPath.<List<String>>read(body, "$[*].frameNumber")).containsExactly(api.frameOf(bike));
        assertThat(categories).containsExactly("LIGHTS");
        assertThat(statuses).containsExactly("OPEN");
    }

    @Test
    @DisplayName("My reports are listed the latest first")
    void testLatestFirst() throws Exception {
        String older = JsonPath.read(report(rider, bike, "TYRE").andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(), "$.ticketId");
        report(rider, bike, "LIGHTS").andExpect(status().isCreated());
        jdbc.update("UPDATE maintenance_tickets SET opened_at = opened_at - interval '1 hour' WHERE id = ?", older);

        String body = mvc.perform(get(REPORTS).header("Authorization", api.bearer(rider)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        List<String> categories = JsonPath.read(body, "$[*].category");
        assertThat(categories).containsExactly("LIGHTS", "TYRE");
    }

    @Test
    @DisplayName("A bike another user rides, or reserved, is 409; its own user may report it")
    void testBikeOfAnotherUser() throws Exception {
        api.startRide(rider, bike).andExpect(status().isCreated());
        AppUser holder = api.endUser();
        String reserved = api.availableBike();
        api.reserve(holder, reserved, ApiFixture.inMinutes(5), ApiFixture.inMinutes(35)).andExpect(status().isCreated());

        for (String held : List.of(bike, reserved)) {
            report(api.endUser(), held, "BRAKES").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("bike is in use or reserved by another user"));
        }
        report(rider, bike, "BRAKES").andExpect(status().isCreated());
        report(holder, reserved, "BRAKES").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("The holder of a plan reports a problem with its bike; nobody else does")
    void testPlanBike() throws Exception {
        String planBike = api.freePlanBike("E_BIKE");
        jdbc.update("UPDATE bikes SET state = 'MAINTENANCE' WHERE bike_usage = 'PLAN' AND type = 'E_BIKE'"
            + " AND state = 'AVAILABLE' AND id <> ?", planBike);
        mvc.perform(put("/api/me/payment-card").header("Authorization", api.bearer(rider))
            .contentType(MediaType.APPLICATION_JSON).content("{\"cardToken\":\"tok_visa\"}"))
            .andExpect(status().isNoContent());
        api.subscribe(rider, "MONTH", "E_BIKE").andExpect(status().isCreated());

        report(api.endUser(), planBike, "LOCK").andExpect(status().isConflict());
        report(rider, planBike, "LOCK").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("The same problem is reported again only once its ticket is closed: 409 meanwhile")
    void testRepeatedReport() throws Exception {
        String ticket = JsonPath.read(report(rider, bike, "BRAKES").andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(), "$.ticketId");

        report(rider, bike, "BRAKES").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("this problem is already reported"));

        AppUser technician = api.user(Role.TECHNICIAN);
        mvc.perform(patch("/api/tickets/" + ticket + "/assignee").header("Authorization", api.operator())
                .contentType(MediaType.APPLICATION_JSON).content("{\"technicianId\":\"%s\"}".formatted(technician.getId())))
            .andExpect(status().isOk());
        mvc.perform(patch("/api/tickets/" + ticket + "/close").header("Authorization", api.bearer(technician))
                .contentType(MediaType.APPLICATION_JSON).content("{\"resolution\":\"brakes adjusted\"}"))
            .andExpect(status().isOk());
        assertThat(api.bikeState(bike)).isEqualTo("AVAILABLE");
        report(rider, bike, "BRAKES").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Concurrent reports of the same problem open one ticket")
    void testConcurrentReports() throws Exception {
        int attempts = 6;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < attempts; i++) {
                AppUser reporter = api.endUser();
                results.add(pool.submit(() -> {
                    start.await();
                    return report(reporter, bike, "BRAKES").andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();

            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }
            assertThat(statuses).containsOnly(201, 409).containsOnlyOnce(201);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT open_tickets FROM bikes WHERE id = ?", Integer.class, bike)).isEqualTo(1);
    }

    @Test
    @DisplayName("The database refuses a second open report of the same problem")
    void testOpenReportIndex() throws Exception {
        report(rider, bike, "LOCK").andExpect(status().isCreated());

        assertThatThrownBy(() -> jdbc.update("INSERT INTO maintenance_tickets (id, bike_id, severity, status, opened_at,"
            + " deadline, reporter_id, category) VALUES (?, ?, 'HIGH', 'OPEN', now(), now() + interval '8 hours', ?, 'LOCK')",
            ApiFixture.unique("k"), bike, rider.getId()))
            .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("uq_tickets_open_report");
    }

    @Test
    @DisplayName("A user with 3 open safety reports opens no fourth one: 409")
    void testSafetyReportLimit() throws Exception {
        for (int i = 0; i < 3; i++) {
            report(rider, api.availableBike(), "BRAKES").andExpect(status().isCreated());
        }

        report(rider, bike, "BRAKES").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("you have too many open safety reports"));
        assertThat(api.bikeState(bike)).isEqualTo("AVAILABLE");
        report(rider, bike, "TYRE").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("An unknown category, or no bike, is 400")
    void testInvalid() throws Exception {
        report(rider, bike, "WHEELS").andExpect(status().isBadRequest());
        mvc.perform(post(REPORTS).header("Authorization", api.bearer(rider)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"category\":\"TYRE\"}")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("A description longer than 500 characters is 400")
    void testLongDescription() throws Exception {
        mvc.perform(post(REPORTS).header("Authorization", api.bearer(rider)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"bikeId\":\"%s\",\"category\":\"TYRE\",\"description\":\"%s\"}".formatted(bike, "x".repeat(501))))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("An unknown bike is 404")
    void testUnknownBike() throws Exception {
        report(rider, "no-such-bike", "TYRE").andExpect(status().isNotFound())
            .andExpect(jsonPath("$.detail").value("bike not found"));
    }

    @Test
    @DisplayName("A retired bike is 409: it never returns to service (BR-26)")
    void testRetiredBike() throws Exception {
        mvc.perform(patch("/api/bikes/" + bike + "/retire").header("Authorization", api.operator()))
            .andExpect(status().isOk());

        report(rider, bike, "TYRE").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("bike is retired"));
    }

    @Test
    @DisplayName("Reporting or listing without a token is 401")
    void testAnonymous() throws Exception {
        mvc.perform(get(REPORTS)).andExpect(status().isUnauthorized());
        mvc.perform(post(REPORTS).contentType(MediaType.APPLICATION_JSON)
            .content("{\"bikeId\":\"%s\",\"category\":\"TYRE\"}".formatted(bike))).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Problem reports are the end user's own: any other role is 403")
    @EnumSource(value = Role.class, names = {"OPERATOR", "TECHNICIAN", "CLIENT_MANAGER", "ADMIN"})
    void testOtherRoles(Role role) throws Exception {
        AppUser staff = api.user(role);
        report(staff, bike, "TYRE").andExpect(status().isForbidden());
        mvc.perform(get(REPORTS).header("Authorization", api.bearer(staff))).andExpect(status().isForbidden());
    }
}
