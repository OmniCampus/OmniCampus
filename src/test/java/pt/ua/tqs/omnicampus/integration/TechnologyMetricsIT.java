package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;
import pt.ua.tqs.omnicampus.analytics.application.RequestMetrics;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.TelemetryOutcome;
import pt.ua.tqs.omnicampus.domain.TelemetryReading;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;
import pt.ua.tqs.omnicampus.service.TelemetryPort;

/** SCRUM-85, BR-34: the technology metrics of the client backoffice, and the same measures for Prometheus. */
class TechnologyMetricsIT extends AbstractOmniCampusIT {

    private static final String METRICS = "/api/kpis/technology";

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

    @Autowired
    private RequestMetrics requestMetrics;

    @Autowired
    private BikeRepository bikes;

    private ApiFixture api;
    private String manager;

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
        manager = api.bearer(api.user(Role.CLIENT_MANAGER));
    }

    private String metrics() throws Exception {
        return mvc.perform(get(METRICS).header("Authorization", manager)).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
    }

    @Test
    @DisplayName("Requests to the API show up in the latency and the error rate of the last hour and the last day")
    void testRequests() throws Exception {
        for (int i = 0; i < 3; i++) {
            mvc.perform(get("/api/terminals").header("Authorization", api.bearer(api.endUser()))).andExpect(status().isOk());
        }

        String body = metrics();

        int hour = JsonPath.read(body, "$.lastHour.requests");
        int day = JsonPath.read(body, "$.lastDay.requests");
        assertThat(hour).isGreaterThanOrEqualTo(3);
        assertThat(day).isGreaterThanOrEqualTo(hour);
        Number p50 = JsonPath.read(body, "$.lastHour.p50Ms");
        Number p95 = JsonPath.read(body, "$.lastHour.p95Ms");
        assertThat(p50.longValue()).isLessThanOrEqualTo(p95.longValue());
        Number errorRate = JsonPath.read(body, "$.lastHour.errorRatePercent");
        assertThat(errorRate.doubleValue()).isBetween(0.0, 100.0);
        List<String> mapSlo = JsonPath.read(body, "$.slos[?(@.id == 'SLO2')].target");
        assertThat(mapSlo).containsExactly("p95 of GET /api/terminals < 300 ms");
    }

    @Test
    @DisplayName("A request is recorded under its route, never under the id in its path")
    void testRouteIsThePattern() throws Exception {
        String bike = api.availableBike();

        mvc.perform(get("/api/bikes/" + bike).header("Authorization", api.operator())).andExpect(status().isOk());

        assertThat(requestMetrics.p95Ms("GET /api/bikes/{id}", Duration.ofHours(1))).isNotNull();
        assertThat(requestMetrics.p95Ms("GET /api/bikes/" + bike, Duration.ofHours(1))).isNull();
    }

    @Test
    @DisplayName("The time covers the security checks: a request they refuse is recorded as well, as unmapped")
    void testRefusedRequestIsRecorded() throws Exception {
        int before = requestMetrics.millisOf("GET unmapped", Duration.ofHours(1)).size();

        mvc.perform(get("/api/terminals")).andExpect(status().isUnauthorized());

        assertThat(requestMetrics.millisOf("GET unmapped", Duration.ofHours(1))).hasSize(before + 1);
    }

    @Test
    @DisplayName("A bike whose last reading is exactly as old as the max age is stale, as it is no longer offered (BR-04)")
    void testStaleBoundary() throws Exception {
        String bike = api.availableBike();
        Instant reported = Instant.now().truncatedTo(ChronoUnit.SECONDS).minusSeconds(60);
        jdbc.update("UPDATE bikes SET last_telemetry_at = ? WHERE id = ?", Timestamp.from(reported), bike);
        long atTheLimit = bikes.countStaleTelemetry(reported);
        long justBefore = bikes.countStaleTelemetry(reported.minusMillis(1));

        assertThat(atTheLimit).isEqualTo(justBefore + 1);
    }

    @Test
    @DisplayName("An applied reading adds its lag, and a bike that never reported counts as stale")
    void testTelemetry() throws Exception {
        String before = metrics();
        int readingsBefore = JsonPath.read(before, "$.telemetry.readingsLastHour");
        int staleBefore = JsonPath.read(before, "$.telemetry.staleBikes");

        String terminal = api.terminal(5);
        String reporting = api.bike(terminal, "SHORT");
        api.bike(terminal, "SHORT");
        String frame = JsonPath.read(mvc.perform(get("/api/bikes/" + reporting).header("Authorization", api.operator()))
            .andReturn().getResponse().getContentAsString(), "$.frameNumber");
        assertThat(telemetry.accept(new TelemetryReading(frame, Instant.now().minusSeconds(2), 80, false, 40.63,
            -8.65, terminal, true))).isEqualTo(TelemetryOutcome.APPLIED);

        String after = metrics();

        assertThat((int) JsonPath.read(after, "$.telemetry.readingsLastHour")).isEqualTo(readingsBefore + 1);
        assertThat(((Number) JsonPath.read(after, "$.telemetry.lagMaxMs")).longValue()).isGreaterThanOrEqualTo(2000);
        assertThat((int) JsonPath.read(after, "$.telemetry.staleBikes")).isEqualTo(staleBefore + 1);
        mvc.perform(get(METRICS).header("Authorization", manager))
            .andExpect(jsonPath("$.telemetry.staleAfterMinutes").value(5));
    }

    @Test
    @DisplayName("The same measures are exposed for scraping at /actuator/prometheus, without a token")
    void testPrometheus() throws Exception {
        mvc.perform(get("/api/terminals").header("Authorization", api.bearer(api.endUser()))).andExpect(status().isOk());

        String scrape = mvc.perform(get("/actuator/prometheus")).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();

        assertThat(scrape).contains("http_server_requests_seconds_bucket", "omnicampus_telemetry_lag_seconds",
            "omnicampus_telemetry_stale_bikes");
    }

    @Test
    @DisplayName("Reading the metrics without a token is 401")
    void testAnonymous() throws Exception {
        mvc.perform(get(METRICS)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("The metrics are for the client backoffice: end users, operators and technicians get 403")
    @EnumSource(value = Role.class, names = {"END_USER", "OPERATOR", "TECHNICIAN"})
    void testForbidden(Role role) throws Exception {
        mvc.perform(get(METRICS).header("Authorization", api.bearer(api.user(role)))).andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Client managers and admins read the metrics")
    @EnumSource(value = Role.class, names = {"CLIENT_MANAGER", "ADMIN"})
    void testAllowed(Role role) throws Exception {
        mvc.perform(get(METRICS).header("Authorization", api.bearer(api.user(role)))).andExpect(status().isOk());
    }
}
