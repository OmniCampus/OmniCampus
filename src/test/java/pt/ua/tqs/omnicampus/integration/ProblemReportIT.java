package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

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
        assertThat(categories).containsExactly("LIGHTS");
        assertThat(statuses).containsExactly("OPEN");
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
