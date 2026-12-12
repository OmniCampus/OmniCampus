package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** SCRUM-73: the fleet dashboard read from PostgreSQL. The database is shared, so each test looks at its own rows. */
@Import(TestClockConfig.class)
class FleetDashboardIT extends AbstractOmniCampusIT {

    private static final String DASHBOARD = "/api/operator/fleet-dashboard";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MutableClock clock;

    private ApiFixture api;

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private String dashboard() throws Exception {
        return mvc.perform(get(DASHBOARD).header("Authorization", api.operator()))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    @DisplayName("A terminal shows its docked bikes per pool and state and its occupancy")
    void testTerminal() throws Exception {
        String terminal = api.terminal(4);
        api.availableBike(terminal);
        api.bike(terminal, "PLAN");

        String body = dashboard();

        Map<String, Object> status = JsonPath.<List<Map<String, Object>>>read(body,
            "$.terminals[?(@.id == '" + terminal + "')]").getFirst();
        assertThat(status.get("docks")).isEqualTo(4);
        assertThat(status.get("docked")).isEqualTo(2);
        assertThat(status.get("occupancyPercent").toString()).isEqualTo("50.0");
        assertThat(JsonPath.<List<String>>read(body, "$.terminals[?(@.id == '" + terminal + "')].bikes[*]"
            + "['usage','state','bikes']").toString())
            .isEqualTo("[{\"usage\":\"SHORT\",\"state\":\"AVAILABLE\",\"bikes\":1},"
                + "{\"usage\":\"PLAN\",\"state\":\"MAINTENANCE\",\"bikes\":1}]");
    }

    @Test
    @DisplayName("The dashboard is computed at the request: generatedAt is the time of the request")
    void testGeneratedNow() throws Exception {
        Instant now = Instant.parse("2027-04-01T09:00:00Z");
        clock.set(now);

        mvc.perform(get(DASHBOARD).header("Authorization", api.operator())).andExpect(status().isOk())
            .andExpect(jsonPath("$.generatedAt").value(now.toString()))
            .andExpect(jsonPath("$.batteryThreshold").value(20));
    }

    @Test
    @DisplayName("Open tickets are listed by SLA deadline; closed ones are not")
    void testOpenTickets() throws Exception {
        String terminal = api.terminal(4);
        String normal = open(api.bike(terminal, "SHORT"), "NORMAL");
        clock.set(Instant.now().plusSeconds(3600));
        String high = open(api.bike(terminal, "SHORT"), "HIGH");
        String closed = open(api.bike(terminal, "SHORT"), "HIGH");
        close(closed);

        List<String> ids = JsonPath.read(dashboard(), "$.openTickets[*].id");

        assertThat(ids).containsSubsequence(high, normal).doesNotContain(closed);
        List<String> deadlines = JsonPath.read(dashboard(), "$.openTickets[*].deadline");
        assertThat(deadlines.stream().map(Instant::parse).toList()).isSorted();
    }

    @Test
    @DisplayName("Plans flagged NOT_RETURNED are listed with their bike and the holder's id")
    void testNotReturnedPlans() throws Exception {
        String bike = api.bike(api.terminal(4), "PLAN");
        AppUser holder = api.endUser();
        String plan = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO rental_plans (id, user_id, bike_id, plan_type, start_date, end_date, price, status, "
                + "created_at) VALUES (?, ?, ?, 'MONTH', ?, ?, 15.00, 'NOT_RETURNED', ?)", plan, holder.getId(), bike,
            LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 30), Timestamp.from(Instant.now()));

        String body = dashboard();

        List<Map<String, Object>> listed = JsonPath.read(body, "$.notReturnedPlans[?(@.id == '" + plan + "')]");
        assertThat(listed).singleElement().satisfies(entry -> {
            assertThat(entry.get("bikeId")).isEqualTo(bike);
            assertThat(entry.get("userId")).isEqualTo(holder.getId());
            assertThat(entry.get("endDate")).isEqualTo("2026-01-30");
        });
    }

    @Test
    @DisplayName("Plans not returned are listed the oldest end date first")
    void testNotReturnedOrder() throws Exception {
        String third = notReturned(LocalDate.of(2026, 2, 28));
        String first = notReturned(LocalDate.of(2026, 1, 30));
        String second = notReturned(LocalDate.of(2026, 2, 10));

        List<String> ids = new ArrayList<>(JsonPath.<List<String>>read(dashboard(), "$.notReturnedPlans[*].id"));
        ids.retainAll(List.of(first, second, third));

        assertThat(ids).containsExactly(first, second, third);
        List<String> endDates = JsonPath.read(dashboard(), "$.notReturnedPlans[*].endDate");
        assertThat(endDates.stream().map(LocalDate::parse).toList()).isSorted();
    }

    @Test
    @DisplayName("A deactivated terminal is told apart from an empty one")
    void testDeactivatedTerminal() throws Exception {
        String empty = api.terminal(4);
        String deactivated = api.terminal(4);
        mvc.perform(patch("/api/terminals/" + deactivated + "/deactivate").header("Authorization", api.operator()))
            .andExpect(status().isOk());

        String body = dashboard();

        assertThat(JsonPath.<List<Boolean>>read(body, "$.terminals[?(@.id == '" + empty + "')].active"))
            .containsExactly(true);
        assertThat(JsonPath.<List<Boolean>>read(body, "$.terminals[?(@.id == '" + deactivated + "')].active"))
            .containsExactly(false);
    }

    @Test
    @DisplayName("Reading the dashboard without a token is 401")
    void testAnonymous() throws Exception {
        mvc.perform(get(DASHBOARD)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("End users and client managers get 403")
    @EnumSource(value = Role.class, names = {"END_USER", "CLIENT_MANAGER"})
    void testForbidden(Role role) throws Exception {
        mvc.perform(get(DASHBOARD).header("Authorization", api.bearer(api.user(role)))).andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Operators, technicians and admins read the dashboard")
    @EnumSource(value = Role.class, names = {"OPERATOR", "TECHNICIAN", "ADMIN"})
    void testAllowed(Role role) throws Exception {
        mvc.perform(get(DASHBOARD).header("Authorization", api.bearer(api.user(role)))).andExpect(status().isOk());
    }

    private void close(String ticket) throws Exception {
        AppUser technician = api.user(Role.TECHNICIAN);
        mvc.perform(patch("/api/tickets/" + ticket + "/assignee").header("Authorization", api.operator())
                .contentType(MediaType.APPLICATION_JSON).content("{\"technicianId\":\"%s\"}".formatted(technician.getId())))
            .andExpect(status().isOk());
        mvc.perform(patch("/api/tickets/" + ticket + "/close").header("Authorization", api.bearer(technician))
                .contentType(MediaType.APPLICATION_JSON).content("{\"resolution\":\"fixed\"}"))
            .andExpect(status().isOk());
    }

    /** A plan of a new user and bike that ended on {@code endDate} and was not returned; returns its id. */
    private String notReturned(LocalDate endDate) throws Exception {
        String plan = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO rental_plans (id, user_id, bike_id, plan_type, start_date, end_date, price, status, "
                + "created_at) VALUES (?, ?, ?, 'MONTH', ?, ?, 15.00, 'NOT_RETURNED', ?)", plan, api.endUser().getId(),
            api.bike(api.terminal(4), "PLAN"), endDate.minusDays(29), endDate, Timestamp.from(Instant.now()));
        return plan;
    }

    private String open(String bike, String severity) throws Exception {
        return ApiFixture.id(mvc.perform(post("/api/tickets").header("Authorization", api.operator())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"bikeId\":\"%s\",\"severity\":\"%s\"}".formatted(bike, severity))));
    }
}
