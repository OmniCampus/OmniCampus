package pt.ua.tqs.omnicampus.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** Assigning tickets to technicians and their work lists (SCRUM-77, BR-31), against PostgreSQL. */
class TicketAssignIT extends AbstractOmniCampusIT {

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

    private String ticket(String severity) throws Exception {
        return ApiFixture.id(mvc.perform(post("/api/tickets").header("Authorization", api.operator())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"bikeId\":\"%s\",\"severity\":\"%s\"}".formatted(api.bike(api.terminal(5), "SHORT"), severity))));
    }

    private ResultActions assign(String bearer, String ticket, String technicianId) throws Exception {
        return mvc.perform(patch("/api/tickets/" + ticket + "/assignee").header("Authorization", bearer)
            .contentType(MediaType.APPLICATION_JSON).content("{\"technicianId\":\"%s\"}".formatted(technicianId)));
    }

    @Test
    @DisplayName("Anonymous requests to assign tickets or read a work list get 401")
    void testAnonymous() throws Exception {
        mvc.perform(patch("/api/tickets/k/assignee").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/tickets/work-list")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Only operators and admins assign tickets")
    @EnumSource(value = Role.class, names = {"END_USER", "TECHNICIAN", "CLIENT_MANAGER"})
    void testForbiddenToAssign(Role role) throws Exception {
        assign(api.bearer(api.user(role)), ticket("NORMAL"), api.user(Role.TECHNICIAN).getId())
            .andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Only technicians have a work list")
    @EnumSource(value = Role.class, names = {"END_USER", "OPERATOR", "CLIENT_MANAGER", "ADMIN"})
    void testForbiddenWorkList(Role role) throws Exception {
        mvc.perform(get("/api/tickets/work-list").header("Authorization", api.bearer(api.user(role))))
            .andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("An assigned ticket is in that technician's work list only, the nearest deadline first")
    @EnumSource(value = Role.class, names = {"OPERATOR", "ADMIN"})
    void testAssignAndWorkList(Role role) throws Exception {
        AppUser bruno = api.user(Role.TECHNICIAN);
        String normal = ticket("NORMAL");
        String high = ticket("HIGH");
        String bearer = api.bearer(api.user(role));

        assign(bearer, normal, bruno.getId())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ASSIGNED"))
            .andExpect(jsonPath("$.assignedTechnicianId").value(bruno.getId()));
        assign(bearer, high, bruno.getId()).andExpect(status().isOk());

        mvc.perform(get("/api/tickets/work-list").header("Authorization", api.bearer(bruno)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].id").value(high))
            .andExpect(jsonPath("$[1].id").value(normal));
        mvc.perform(get("/api/tickets/work-list").header("Authorization", api.bearer(api.user(Role.TECHNICIAN))))
            .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("Tickets with the same deadline are ordered by id, so the work list is always the same")
    void testEqualDeadlines() throws Exception {
        AppUser bruno = api.user(Role.TECHNICIAN);
        String first = ticket("HIGH");
        String second = ticket("HIGH");
        // The fixture gives both tickets the same deadline and the later one the lowest id, so that neither
        // insertion order nor the current order decides between them.
        String tie = "00000000-0000-0000-0000-000000000000";
        Timestamp deadline = Timestamp.from(Instant.parse("2030-01-01T00:00:00Z"));
        jdbc.update("UPDATE maintenance_tickets SET deadline = ? WHERE id = ?", deadline, first);
        jdbc.update("UPDATE maintenance_tickets SET deadline = ?, id = ? WHERE id = ?", deadline, tie, second);
        assign(api.operator(), first, bruno.getId()).andExpect(status().isOk());
        assign(api.operator(), tie, bruno.getId()).andExpect(status().isOk());

        mvc.perform(get("/api/tickets/work-list").header("Authorization", api.bearer(bruno)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(tie))
            .andExpect(jsonPath("$[1].id").value(first));
    }

    @Test
    @DisplayName("A ticket is assigned only to a technician; unknown tickets and users are 404 (BR-31)")
    void testRejections() throws Exception {
        String ticket = ticket("NORMAL");

        assign(api.operator(), ticket, api.endUser().getId())
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("assignee must be a technician"));
        mvc.perform(get("/api/tickets/" + ticket).header("Authorization", api.operator()))
            .andExpect(jsonPath("$.status").value("OPEN"));
        assign(api.operator(), ticket, "no-such-user").andExpect(status().isNotFound());
        assign(api.operator(), "no-such-ticket", api.user(Role.TECHNICIAN).getId()).andExpect(status().isNotFound());
        mvc.perform(patch("/api/tickets/" + ticket + "/assignee").header("Authorization", api.operator())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest());
    }
}
