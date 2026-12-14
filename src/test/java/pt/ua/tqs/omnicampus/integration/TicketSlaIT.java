package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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

/** SCRUM-79, BR-30: the SLA flag of each ticket, and the operator's queue with the urgent tickets first. */
@Import(TestClockConfig.class)
class TicketSlaIT extends AbstractOmniCampusIT {

    private static final List<String> RANK = List.of("BREACHED", "AT_RISK", "ON_TRACK");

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
    private Instant now;

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
        now = clock.instant().truncatedTo(ChronoUnit.MINUTES);
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    /** A ticket for a new bike, opened {@code ago} before now; returns its id. */
    private String ticketOpened(String severity, Duration ago) throws Exception {
        String bike = api.bike(api.terminal(5), "SHORT");
        clock.set(now.minus(ago));
        String id = ApiFixture.id(mvc.perform(post("/api/tickets").header("Authorization", api.operator())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"bikeId\":\"%s\",\"severity\":\"%s\"}".formatted(bike, severity))));
        clock.set(now);
        return id;
    }

    private String queue() throws Exception {
        return mvc.perform(get("/api/tickets/queue").header("Authorization", api.operator()))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    @DisplayName("Each ticket carries its SLA flag: ON_TRACK, AT_RISK with less than 25 % left, BREACHED past the deadline")
    void testFlags() throws Exception {
        String onTrack = ticketOpened("HIGH", Duration.ofHours(1));
        String atRisk = ticketOpened("HIGH", Duration.ofHours(7));
        String breached = ticketOpened("HIGH", Duration.ofHours(9));

        for (Map.Entry<String, String> expected : Map.of(onTrack, "ON_TRACK", atRisk, "AT_RISK", breached, "BREACHED")
            .entrySet()) {
            mvc.perform(get("/api/tickets/" + expected.getKey()).header("Authorization", api.operator()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.sla").value(expected.getValue()));
        }
    }

    @Test
    @DisplayName("The queue names each bike by the number on its frame")
    void testQueueFrameNumbers() throws Exception {
        String ticket = ticketOpened("HIGH", Duration.ofHours(1));

        Map<String, Object> entry = JsonPath.<List<Map<String, Object>>>read(queue(), "$[?(@.id == '" + ticket + "')]")
            .getFirst();

        assertThat(entry.get("frameNumber")).isEqualTo(api.frameOf((String) entry.get("bikeId")));
    }

    @Test
    @DisplayName("The operator's queue lists the open tickets with BREACHED first, then AT_RISK, then ON_TRACK")
    void testQueueOrder() throws Exception {
        String onTrack = ticketOpened("NORMAL", Duration.ofHours(1));
        String atRisk = ticketOpened("HIGH", Duration.ofHours(7));
        String breached = ticketOpened("HIGH", Duration.ofHours(9));

        String body = queue();

        List<String> ids = JsonPath.read(body, "$[*].id");
        List<String> flags = JsonPath.read(body, "$[*].sla");
        List<String> mine = new ArrayList<>(ids);
        mine.retainAll(List.of(onTrack, atRisk, breached));
        assertThat(mine).containsExactly(breached, atRisk, onTrack);
        // The whole queue is ordered by flag, whatever other tests left open in the shared database.
        assertThat(flags.stream().map(RANK::indexOf).toList()).isSorted();
    }

    @Test
    @DisplayName("A ticket closed after its deadline stays BREACHED, and closed tickets leave the queue")
    void testBreachedAfterClosing() throws Exception {
        AppUser technician = api.user(Role.TECHNICIAN);
        String ticket = ticketOpened("HIGH", Duration.ofHours(9));
        mvc.perform(patch("/api/tickets/" + ticket + "/assignee").header("Authorization", api.operator())
                .contentType(MediaType.APPLICATION_JSON).content("{\"technicianId\":\"%s\"}".formatted(technician.getId())))
            .andExpect(status().isOk());
        mvc.perform(patch("/api/tickets/" + ticket + "/close").header("Authorization", api.bearer(technician))
                .contentType(MediaType.APPLICATION_JSON).content("{\"resolution\":\"brakes adjusted\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.sla").value("BREACHED"));

        clock.set(now.plus(Duration.ofDays(3)));

        mvc.perform(get("/api/tickets/" + ticket).header("Authorization", api.operator()))
            .andExpect(jsonPath("$.status").value("CLOSED")).andExpect(jsonPath("$.sla").value("BREACHED"));
        List<String> queued = JsonPath.read(queue(), "$[*].id");
        assertThat(queued).doesNotContain(ticket);
    }

    @Test
    @DisplayName("Reading the queue without a token is 401")
    void testAnonymous() throws Exception {
        mvc.perform(get("/api/tickets/queue")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("The queue is the operator's dashboard: end users, technicians and client managers get 403")
    @EnumSource(value = Role.class, names = {"END_USER", "TECHNICIAN", "CLIENT_MANAGER"})
    void testForbidden(Role role) throws Exception {
        mvc.perform(get("/api/tickets/queue").header("Authorization", api.bearer(api.user(role))))
            .andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Operators and admins read the queue")
    @EnumSource(value = Role.class, names = {"OPERATOR", "ADMIN"})
    void testAllowed(Role role) throws Exception {
        mvc.perform(get("/api/tickets/queue").header("Authorization", api.bearer(api.user(role))))
            .andExpect(status().isOk());
    }
}
