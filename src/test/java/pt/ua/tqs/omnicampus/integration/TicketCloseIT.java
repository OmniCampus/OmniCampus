package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** Closing tickets (SCRUM-78, BR-31): only the assigned technician, and the bike back into service (BR-26). */
class TicketCloseIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    private ApiFixture api;
    private AppUser technician;
    private String bike;

    @BeforeEach
    void setUp() throws Exception {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
        technician = api.user(Role.TECHNICIAN);
        bike = api.bike(api.terminal(5), "SHORT");
    }

    /** Opens a ticket for the test's bike and assigns it to the technician; returns its id. */
    private String assignedTicket(AppUser assignee) throws Exception {
        String ticket = ApiFixture.id(mvc.perform(post("/api/tickets").header("Authorization", api.operator())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"bikeId\":\"%s\",\"severity\":\"HIGH\"}".formatted(bike))));
        mvc.perform(patch("/api/tickets/" + ticket + "/assignee").header("Authorization", api.operator())
                .contentType(MediaType.APPLICATION_JSON).content("{\"technicianId\":\"%s\"}".formatted(assignee.getId())))
            .andExpect(status().isOk());
        return ticket;
    }

    private ResultActions close(String bearer, String ticket, String resolution) throws Exception {
        return mvc.perform(patch("/api/tickets/" + ticket + "/close").header("Authorization", bearer)
            .contentType(MediaType.APPLICATION_JSON).content("{\"resolution\":\"%s\"}".formatted(resolution)));
    }

    @Test
    @DisplayName("The assigned technician closes the ticket: 200, CLOSED with the resolution, and the bike AVAILABLE")
    void testClose() throws Exception {
        String ticket = assignedTicket(technician);

        close(api.bearer(technician), ticket, "brake pads replaced")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CLOSED"))
            .andExpect(jsonPath("$.resolution").value("brake pads replaced"))
            .andExpect(jsonPath("$.closedAt").isNotEmpty())
            .andExpect(jsonPath("$.timeToRepairMinutes").isNumber());

        assertThat(api.bikeState(bike)).isEqualTo("AVAILABLE");
        mvc.perform(get("/api/tickets/work-list").header("Authorization", api.bearer(technician)))
            .andExpect(jsonPath("$[?(@.id == '%s')]".formatted(ticket)).isEmpty());
    }

    @Test
    @DisplayName("With another ticket still open, the bike stays in MAINTENANCE (BR-26, BR-31)")
    void testAnotherTicketOpen() throws Exception {
        String first = assignedTicket(technician);
        assignedTicket(technician);

        close(api.bearer(technician), first, "lights fixed").andExpect(status().isOk());

        assertThat(api.bikeState(bike)).isEqualTo("MAINTENANCE");
    }

    @Test
    @DisplayName("Closing the same ticket from two requests at once closes it once and refuses the other: 409")
    void testConcurrentClose() throws Exception {
        String ticket = assignedTicket(technician);
        List<String> resolutions = List.of("first fix", "second fix");
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(resolutions.size());
        try {
            List<Future<MvcResult>> results = new ArrayList<>();
            for (String resolution : resolutions) {
                results.add(pool.submit(() -> {
                    start.await();
                    return close(api.bearer(technician), ticket, resolution).andReturn();
                }));
            }
            start.countDown();
            List<MvcResult> responses = new ArrayList<>();
            for (Future<MvcResult> result : results) {
                responses.add(result.get(10, TimeUnit.SECONDS));
            }

            assertThat(responses).extracting(r -> r.getResponse().getStatus()).containsExactlyInAnyOrder(200, 409);
            MvcResult conflict = responses.stream()
                .filter(r -> r.getResponse().getStatus() == 409).findFirst().orElseThrow();
            assertThat(JsonPath.<String>read(conflict.getResponse().getContentAsString(), "$.detail"))
                .isEqualTo("ticket is already closed");
        } finally {
            pool.shutdownNow();
        }

        assertThat(jdbc.queryForObject("SELECT status FROM maintenance_tickets WHERE id = ?", String.class, ticket))
            .isEqualTo("CLOSED");
        assertThat(jdbc.queryForObject("SELECT resolution FROM maintenance_tickets WHERE id = ?", String.class, ticket))
            .isIn(resolutions);
        assertThat(api.bikeState(bike)).isEqualTo("AVAILABLE");
        assertThat(jdbc.queryForObject("SELECT open_tickets FROM bikes WHERE id = ?", Integer.class, bike)).isZero();
    }

    @Test
    @DisplayName("Another technician cannot close the ticket: 403, and it stays ASSIGNED")
    void testAnotherTechnician() throws Exception {
        String ticket = assignedTicket(technician);

        close(api.bearer(api.user(Role.TECHNICIAN)), ticket, "done")
            .andExpect(status().isForbidden())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("only the assigned technician can close the ticket"));
        mvc.perform(get("/api/tickets/" + ticket).header("Authorization", api.operator()))
            .andExpect(jsonPath("$.status").value("ASSIGNED"));
    }

    @Test
    @DisplayName("A blank resolution is 400 and the ticket stays ASSIGNED")
    void testBlankResolution() throws Exception {
        String ticket = assignedTicket(technician);

        close(api.bearer(technician), ticket, " ").andExpect(status().isBadRequest());
        mvc.perform(get("/api/tickets/" + ticket).header("Authorization", api.operator()))
            .andExpect(jsonPath("$.status").value("ASSIGNED"));
    }

    @Test
    @DisplayName("Closing an unknown ticket is 404")
    void testUnknown() throws Exception {
        close(api.bearer(technician), "no-such-ticket", "done").andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Closing a ticket without a token is 401")
    void testAnonymous() throws Exception {
        mvc.perform(patch("/api/tickets/k/close").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Only technicians close tickets: any other role is 403")
    @EnumSource(value = Role.class, names = "TECHNICIAN", mode = EnumSource.Mode.EXCLUDE)
    void testOtherRoles(Role role) throws Exception {
        String ticket = assignedTicket(technician);

        close(api.bearer(api.user(role)), ticket, "done").andExpect(status().isForbidden());
    }
}
