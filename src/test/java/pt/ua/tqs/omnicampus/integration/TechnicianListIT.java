package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** SCRUM-77, BR-31: the technicians the operator can assign a ticket to. */
class TechnicianListIT extends AbstractOmniCampusIT {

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

    private List<Map<String, Object>> technicians() throws Exception {
        return JsonPath.read(mvc.perform(get("/api/tickets/technicians").header("Authorization", api.operator()))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$");
    }

    @Test
    @DisplayName("Only technicians are listed, with their id and name and no other personal data")
    void testOnlyTechnicians() throws Exception {
        AppUser technician = api.user(Role.TECHNICIAN);
        AppUser operator = api.user(Role.OPERATOR);

        assertThat(technicians()).contains(Map.of("id", technician.getId(), "name", technician.getFullName()))
            .extracting(each -> each.get("id")).doesNotContain(operator.getId());
    }

    @Test
    @DisplayName("A disabled technician is not offered")
    void testDisabled() throws Exception {
        AppUser technician = api.user(Role.TECHNICIAN);
        mvc.perform(patch("/api/users/" + technician.getId() + "/status")
            .header("Authorization", api.bearer(api.user(Role.ADMIN)))
            .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andExpect(status().isOk());

        assertThat(technicians()).extracting(each -> each.get("id")).doesNotContain(technician.getId());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("Only operators and admins list the technicians")
    @CsvSource({"OPERATOR, 200", "ADMIN, 200", "END_USER, 403", "TECHNICIAN, 403", "CLIENT_MANAGER, 403"})
    void testAccess(Role role, int expected) throws Exception {
        mvc.perform(get("/api/tickets/technicians").header("Authorization", api.bearer(api.user(role))))
            .andExpect(status().is(expected));
        mvc.perform(get("/api/tickets/technicians")).andExpect(status().isUnauthorized());
    }
}
