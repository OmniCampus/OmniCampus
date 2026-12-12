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

/** SCRUM-69, BR-02: the admin lists accounts, changes their role and status, and every change is recorded. */
class AccountAdminIT extends AbstractOmniCampusIT {

    private static final String PASSWORD = "securepassword123";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    private ApiFixture api;
    private AppUser admin;

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
        admin = api.user(Role.ADMIN);
    }

    /** Registers an end user through the API; returns their id. */
    private String registered(String email) throws Exception {
        return JsonPath.read(mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"fullName\":\"Leonor Batista\",\"password\":\"%s\"}".formatted(email,
                    PASSWORD)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions login(String email) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)));
    }

    private ResultActions changeRole(AppUser by, String id, String role) throws Exception {
        return mvc.perform(patch("/api/users/" + id + "/role").header("Authorization", api.bearer(by))
            .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"%s\"}".formatted(role)));
    }

    private ResultActions setEnabled(AppUser by, String id, boolean enabled) throws Exception {
        return mvc.perform(patch("/api/users/" + id + "/status").header("Authorization", api.bearer(by))
            .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":%s}".formatted(enabled)));
    }

    @Test
    @DisplayName("Searching by part of the email, case ignored, finds the account with its role and status")
    void testSearch() throws Exception {
        String email = ApiFixture.unique("leonor").toLowerCase() + "@uvs.example";
        String id = registered(email);

        mvc.perform(get("/api/users").param("query", email.substring(0, email.indexOf('@')).toUpperCase())
                .header("Authorization", api.bearer(admin)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].id").value(id)).andExpect(jsonPath("$[0].email").value(email))
            .andExpect(jsonPath("$[0].fullName").value("Leonor Batista"))
            .andExpect(jsonPath("$[0].role").value("END_USER")).andExpect(jsonPath("$[0].enabled").value(true));
    }

    @Test
    @DisplayName("Filtering by role lists only accounts with that role")
    void testRoleFilter() throws Exception {
        String body = mvc.perform(get("/api/users").param("role", "TECHNICIAN").header("Authorization", api.bearer(admin)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        List<String> roles = JsonPath.read(body, "$[*].role");
        assertThat(roles).isNotEmpty().containsOnly("TECHNICIAN");
    }

    @Test
    @DisplayName("A new role applies at the next login, and the change is recorded with the admin and the time")
    void testChangeRole() throws Exception {
        String email = ApiFixture.unique("role").toLowerCase() + "@uvs.example";
        String id = registered(email);

        changeRole(admin, id, "OPERATOR").andExpect(status().isOk()).andExpect(jsonPath("$.role").value("OPERATOR"));

        login(email).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("OPERATOR"));
        mvc.perform(get("/api/users/" + id + "/changes").header("Authorization", api.bearer(admin)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].field").value("ROLE")).andExpect(jsonPath("$[0].oldValue").value("END_USER"))
            .andExpect(jsonPath("$[0].newValue").value("OPERATOR"))
            .andExpect(jsonPath("$[0].changedBy").value(admin.getId()))
            .andExpect(jsonPath("$[0].changedAt").isNotEmpty());
    }

    @Test
    @DisplayName("A disabled account cannot log in and its token is refused; enabled again, it logs in")
    void testDisable() throws Exception {
        String email = ApiFixture.unique("off").toLowerCase() + "@uvs.example";
        String id = registered(email);
        String token = JsonPath.read(login(email).andReturn().getResponse().getContentAsString(), "$.token");

        setEnabled(admin, id, false).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));

        login(email).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.detail").value("invalid credentials"));
        mvc.perform(get("/api/me").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());

        setEnabled(admin, id, true).andExpect(status().isOk());
        login(email).andExpect(status().isOk());
    }

    @Test
    @DisplayName("The last enabled admin can be neither demoted nor disabled: 409, and nothing changes")
    void testLastAdmin() throws Exception {
        // The other admins of the shared database are disabled for this test only, and enabled again after it.
        List<String> others = jdbc.queryForList("SELECT id FROM app_users WHERE role = 'ADMIN' AND enabled AND id <> ?",
            String.class, admin.getId());
        others.forEach(id -> jdbc.update("UPDATE app_users SET enabled = false WHERE id = ?", id));
        try {
            changeRole(admin, admin.getId(), "OPERATOR").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("there must be at least one enabled admin"));
            setEnabled(admin, admin.getId(), false).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("there must be at least one enabled admin"));

            AppUser second = api.user(Role.ADMIN);
            setEnabled(second, admin.getId(), false).andExpect(status().isOk());
            assertThat(users.findById(admin.getId())).hasValueSatisfying(user -> assertThat(user.isEnabled()).isFalse());
        } finally {
            others.forEach(id -> jdbc.update("UPDATE app_users SET enabled = true WHERE id = ?", id));
        }
    }

    @Test
    @DisplayName("An unknown account is 404, and a missing or unknown role is 400")
    void testInvalid() throws Exception {
        changeRole(admin, "no-such-user", "OPERATOR").andExpect(status().isNotFound())
            .andExpect(jsonPath("$.detail").value("user not found"));
        String id = registered(ApiFixture.unique("bad").toLowerCase() + "@uvs.example");
        changeRole(admin, id, "OWNER").andExpect(status().isBadRequest());
        mvc.perform(patch("/api/users/" + id + "/status").header("Authorization", api.bearer(admin))
            .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Account management without a token is 401")
    void testAnonymous() throws Exception {
        mvc.perform(get("/api/users")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Only admins manage accounts: any other role is 403")
    @EnumSource(value = Role.class, names = {"END_USER", "OPERATOR", "TECHNICIAN", "CLIENT_MANAGER"})
    void testOtherRoles(Role role) throws Exception {
        AppUser other = api.user(role);
        mvc.perform(get("/api/users").header("Authorization", api.bearer(other))).andExpect(status().isForbidden());
        changeRole(other, other.getId(), "ADMIN").andExpect(status().isForbidden());
        setEnabled(other, admin.getId(), false).andExpect(status().isForbidden());
        mvc.perform(get("/api/users/" + admin.getId() + "/changes").header("Authorization", api.bearer(other)))
            .andExpect(status().isForbidden());
    }
}
