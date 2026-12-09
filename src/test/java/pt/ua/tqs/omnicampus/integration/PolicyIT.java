package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** The rules of use (SCRUM-84, BR-33): the client manager reads and changes them, and every change is audited. */
class PolicyIT extends AbstractOmniCampusIT {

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
        jdbc.update("DELETE FROM rule_overrides");
        jdbc.update("DELETE FROM rule_changes");
    }

    @AfterEach
    void restoreDefaults() {
        jdbc.update("DELETE FROM rule_overrides");
        jdbc.update("DELETE FROM rule_changes");
    }

    @Test
    @DisplayName("Anonymous requests to the rules get 401")
    void testAnonymous() throws Exception {
        mvc.perform(get("/api/rules")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/rules/history")).andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/rules/max-short-reservation").contentType(MediaType.APPLICATION_JSON)
            .content("{\"value\":\"90\"}")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Only the client manager reads and changes the rules (BR-33, BR-02)")
    @EnumSource(value = Role.class, names = "CLIENT_MANAGER", mode = EnumSource.Mode.EXCLUDE)
    void testOtherRolesForbidden(Role role) throws Exception {
        String bearer = api.bearer(api.user(role));
        mvc.perform(get("/api/rules").header("Authorization", bearer)).andExpect(status().isForbidden());
        mvc.perform(patch("/api/rules/max-short-reservation").header("Authorization", bearer)
            .contentType(MediaType.APPLICATION_JSON).content("{\"value\":\"90\"}"))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("The client manager changes the maximum short reservation and reads it back")
    void testChangeRule() throws Exception {
        AppUser manager = api.user(Role.CLIENT_MANAGER);

        mvc.perform(patch("/api/rules/max-short-reservation").header("Authorization", api.bearer(manager))
                .contentType(MediaType.APPLICATION_JSON).content("{\"value\":\"90\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.key").value("max-short-reservation"))
            .andExpect(jsonPath("$.value").value("90"));

        String body = mvc.perform(get("/api/rules").header("Authorization", api.bearer(manager)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(valueOf(body, "max-short-reservation")).isEqualTo("90");
        assertThat(jdbc.queryForObject("SELECT value FROM rule_overrides WHERE rule_key = 'max-short-reservation'",
            String.class)).isEqualTo("90");
    }

    @Test
    @DisplayName("A change records the old value, the new value, the author and the time (BR-33)")
    void testChangeIsAudited() throws Exception {
        AppUser manager = api.user(Role.CLIENT_MANAGER);
        mvc.perform(patch("/api/rules/max-short-reservation").header("Authorization", api.bearer(manager))
                .contentType(MediaType.APPLICATION_JSON).content("{\"value\":\"90\"}"))
            .andExpect(status().isOk());

        mvc.perform(get("/api/rules/history").header("Authorization", api.bearer(manager)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].rule").value("max-short-reservation"))
            .andExpect(jsonPath("$[0].oldValue").value("120"))
            .andExpect(jsonPath("$[0].newValue").value("90"))
            .andExpect(jsonPath("$[0].changedBy").value(manager.getFullName()))
            .andExpect(jsonPath("$[0].changedAt").isNotEmpty());
    }

    @ParameterizedTest(name = "{0} = {1}")
    @DisplayName("An invalid value is rejected with a validation error and changes nothing (BR-33)")
    @CsvSource({"max-short-reservation, 0", "deposit, -5", "overtime-fine-per-block, -1",
        "terminal-allowed-capacity, 99"})
    void testInvalidValue(String key, String value) throws Exception {
        AppUser manager = api.user(Role.CLIENT_MANAGER);

        mvc.perform(patch("/api/rules/" + key).header("Authorization", api.bearer(manager))
                .contentType(MediaType.APPLICATION_JSON).content("{\"value\":\"" + value + "\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").isNotEmpty());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rule_overrides", Long.class)).isZero();
    }

    @Test
    @DisplayName("An unknown rule is a 404")
    void testUnknownRule() throws Exception {
        mvc.perform(patch("/api/rules/free-bikes-for-all").header("Authorization", api.bearer(api.user(Role.CLIENT_MANAGER)))
                .contentType(MediaType.APPLICATION_JSON).content("{\"value\":\"yes\"}"))
            .andExpect(status().isNotFound());
    }

    @SuppressWarnings("unchecked")
    private static String valueOf(String body, String key) {
        List<String> values = JsonPath.read(body, "$[?(@.key=='" + key + "')].value");
        return values.get(0);
    }
}
