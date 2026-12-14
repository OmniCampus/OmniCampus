package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.junit.jupiter.api.RepeatedTest;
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
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.identity.application.AccountService;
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

    @Autowired
    private AccountService accounts;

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
        AppUser technician = api.user(Role.TECHNICIAN);
        String body = mvc.perform(get("/api/users").param("role", "TECHNICIAN").header("Authorization", api.bearer(admin)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        List<String> roles = JsonPath.read(body, "$[*].role");
        List<String> ids = JsonPath.read(body, "$[*].id");
        assertThat(ids).contains(technician.getId()).doesNotContain(admin.getId());
        assertThat(roles).containsOnly("TECHNICIAN");
    }

    @Test
    @DisplayName("% and _ in a search are the characters themselves, not wildcards")
    void testSearchIsLiteral() throws Exception {
        String local = ApiFixture.unique("lit").toLowerCase();
        String withUnderscore = registered(local + "_x@uvs.example");
        registered(local + "ax@uvs.example");

        String body = mvc.perform(get("/api/users").param("query", local + "_x").header("Authorization", api.bearer(admin)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> ids = JsonPath.read(body, "$[*].id");
        assertThat(ids).containsExactly(withUnderscore);
        mvc.perform(get("/api/users").param("query", local + "%").header("Authorization", api.bearer(admin)))
            .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("A demoted admin's old token is refused at once, so they cannot promote themselves back: 401")
    void testTokenOfADemotedAdmin() throws Exception {
        AppUser second = api.user(Role.ADMIN);
        String oldToken = api.bearer(second);
        mvc.perform(get("/api/users").header("Authorization", oldToken)).andExpect(status().isOk());

        changeRole(admin, second.getId(), "END_USER").andExpect(status().isOk());

        mvc.perform(get("/api/users").header("Authorization", oldToken)).andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/users/" + second.getId() + "/role").header("Authorization", oldToken)
            .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"ADMIN\"}")).andExpect(status().isUnauthorized());
        assertThat(users.findById(second.getId())).hasValueSatisfying(user ->
            assertThat(user.getRole()).isEqualTo(Role.END_USER));
    }

    /** Runs both changes at the same time and returns the message of each one refused. */
    private List<String> concurrently(Runnable... changes) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(changes.length);
        try {
            List<Future<String>> results = new ArrayList<>();
            for (Runnable change : changes) {
                results.add(pool.submit(() -> {
                    start.await();
                    try {
                        change.run();
                        return null;
                    } catch (BusinessRuleViolationException e) {
                        return e.getMessage();
                    }
                }));
            }
            start.countDown();
            List<String> refused = new ArrayList<>();
            for (Future<String> result : results) {
                if (result.get() != null) {
                    refused.add(result.get());
                }
            }
            return refused;
        } finally {
            pool.shutdownNow();
        }
    }

    @RepeatedTest(5)
    @DisplayName("The last two admins removing each other at the same time: exactly one succeeds")
    void testConcurrentRemovalOfTheLastAdmins() throws Exception {
        AppUser second = api.user(Role.ADMIN);
        List<String> others = jdbc.queryForList("SELECT id FROM app_users WHERE role = 'ADMIN' AND enabled"
            + " AND id NOT IN (?, ?)", String.class, admin.getId(), second.getId());
        others.forEach(id -> jdbc.update("UPDATE app_users SET enabled = false WHERE id = ?", id));
        try {
            List<String> refused = concurrently(
                () -> accounts.changeRole(admin.getEmail(), second.getId(), Role.OPERATOR),
                () -> accounts.setEnabled(second.getEmail(), admin.getId(), false));

            assertThat(refused).containsExactly("there must be at least one enabled admin");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM app_users WHERE role = 'ADMIN' AND enabled",
                Integer.class)).isEqualTo(1);
        } finally {
            others.forEach(id -> jdbc.update("UPDATE app_users SET enabled = true WHERE id = ?", id));
        }
    }

    @RepeatedTest(5)
    @DisplayName("Concurrent role and status changes of one account are both kept, as the history says")
    void testConcurrentChangesOfOneAccount() throws Exception {
        AppUser target = api.user(Role.OPERATOR);

        assertThat(concurrently(
            () -> accounts.changeRole(admin.getEmail(), target.getId(), Role.TECHNICIAN),
            () -> accounts.setEnabled(admin.getEmail(), target.getId(), false))).isEmpty();

        assertThat(users.findById(target.getId())).hasValueSatisfying(user -> {
            assertThat(user.getRole()).isEqualTo(Role.TECHNICIAN);
            assertThat(user.isEnabled()).isFalse();
        });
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
            .andExpect(jsonPath("$[0].changedByName").value(admin.getFullName()))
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
