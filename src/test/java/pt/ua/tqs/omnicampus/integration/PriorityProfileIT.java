package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.PriorityClaim;
import pt.ua.tqs.omnicampus.domain.PriorityClaimStatus;
import pt.ua.tqs.omnicampus.domain.PriorityCriterion;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.UserGroup;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.repository.PriorityClaimRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** The priority profile (SCRUM-67): BR-03 privacy, BR-16 tiers and the client manager's verification. */
class PriorityProfileIT extends AbstractOmniCampusIT {

    private static final String PASSWORD = "securepassword123";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private PriorityClaimRepository claims;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper mapper = new ObjectMapper();
    private ApiFixture api;
    private String lastRegisteredEmail;

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
    }

    @Test
    @DisplayName("Anonymous callers cannot see a profile or declare a criterion")
    void testAnonymous() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/me/priority-claims").contentType(MediaType.APPLICATION_JSON)
            .content("{\"criterion\":\"REDUCED_MOBILITY\"}")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0} on /api/me -> {1}")
    @DisplayName("Only end users have a priority profile, even an operator is refused")
    @CsvSource({"OPERATOR, 403", "TECHNICIAN, 403", "CLIENT_MANAGER, 403", "ADMIN, 403"})
    void testNonEndUserRefused(Role role, int expected) throws Exception {
        AppUser user = api.user(role);
        mvc.perform(get("/api/me").header("Authorization", api.bearer(user)))
            .andExpect(status().is(expected));
        mvc.perform(post("/api/me/priority-claims").header("Authorization", api.bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content("{\"criterion\":\"REDUCED_MOBILITY\"}"))
            .andExpect(status().is(expected));
    }

    @Test
    @DisplayName("A new student has no claims and the lowest end-user tier")
    void testEmptyProfile() throws Exception {
        String token = register(UserGroup.STUDENT);
        mvc.perform(get("/api/me").header("Authorization", token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.group").value("STUDENT"))
            .andExpect(jsonPath("$.tier").value(3))
            .andExpect(jsonPath("$.claims").isEmpty());
    }

    @Test
    @DisplayName("Registration without a group creates a student, so the old contract still works")
    void testDefaultGroupIsStudent() throws Exception {
        String token = register(null);
        mvc.perform(get("/api/me").header("Authorization", token))
            .andExpect(jsonPath("$.group").value("STUDENT"))
            .andExpect(jsonPath("$.tier").value(3));
    }

    @Test
    @DisplayName("A declared criterion is pending and does not raise the tier yet")
    void testUndeclaredClaimDoesNotCount() throws Exception {
        String token = register(UserGroup.STUDENT);
        mvc.perform(post("/api/me/priority-claims").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"criterion\":\"REDUCED_MOBILITY\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.criterion").value("REDUCED_MOBILITY"))
            .andExpect(jsonPath("$.status").value("PENDING"));
        mvc.perform(get("/api/me").header("Authorization", token))
            .andExpect(jsonPath("$.tier").value(3))
            .andExpect(jsonPath("$.claims[0].status").value("PENDING"));
    }

    @Test
    @DisplayName("A criterion can be declared only once")
    void testDuplicateDeclaration() throws Exception {
        String token = register(UserGroup.STUDENT);
        declare(token, "REDUCED_MOBILITY").andExpect(status().isCreated());
        declare(token, "REDUCED_MOBILITY")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("criterion already declared"));
    }

    @Test
    @DisplayName("The database itself refuses a second live claim of the same criterion by one user")
    void testDuplicateClaimConstraint() {
        AppUser user = api.endUser();
        claims.saveAndFlush(PriorityClaim.declare(UUID.randomUUID().toString(), user.getId(),
            PriorityCriterion.REDUCED_MOBILITY, Instant.now()));

        assertThatThrownBy(() -> claims.saveAndFlush(PriorityClaim.declare(
                UUID.randomUUID().toString(), user.getId(), PriorityCriterion.REDUCED_MOBILITY, Instant.now())))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("The database keeps every rejected claim and allows one live claim next to them")
    void testRejectionsStayOnRecord() {
        AppUser user = api.endUser();
        for (int rejection = 0; rejection < 2; rejection++) {
            PriorityClaim claim = PriorityClaim.declare(UUID.randomUUID().toString(), user.getId(),
                PriorityCriterion.REDUCED_MOBILITY, Instant.now());
            claim.decide(PriorityClaimStatus.REJECTED, "no supporting document", null, Instant.now());
            claims.saveAndFlush(claim);
        }
        claims.saveAndFlush(PriorityClaim.declare(UUID.randomUUID().toString(), user.getId(),
            PriorityCriterion.REDUCED_MOBILITY, Instant.now()));

        assertThat(claims.findByUserIdOrderByDeclaredAt(user.getId())).hasSize(3);
    }

    @Test
    @DisplayName("A verified reduced mobility claim moves the student to tier 1; the decision is recorded")
    void testVerificationRaisesTheTier() throws Exception {
        String owner = register(UserGroup.STUDENT);
        String claim = JsonPath.read(declare(owner, "REDUCED_MOBILITY").andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(), "$.id");
        String manager = api.bearer(api.user(Role.CLIENT_MANAGER));

        mvc.perform(post("/api/client/priority-claims/" + claim + "/decision").header("Authorization", manager)
                .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"VERIFIED\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("VERIFIED"));

        mvc.perform(get("/api/me").header("Authorization", owner))
            .andExpect(jsonPath("$.tier").value(1))
            .andExpect(jsonPath("$.claims[0].status").value("VERIFIED"));
    }

    @Test
    @DisplayName("A verified staff distance claim leaves the staff member in tier 4")
    void testStaffDistanceTier() throws Exception {
        String owner = register(UserGroup.STAFF);
        String claim = JsonPath.read(declare(owner, "DISTANCE_OVER_3_KM").andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(), "$.id");
        String manager = api.bearer(api.user(Role.CLIENT_MANAGER));

        mvc.perform(get("/api/me").header("Authorization", owner)).andExpect(jsonPath("$.tier").value(4));
        decide(manager, claim, "VERIFIED", null).andExpect(status().isOk());
        mvc.perform(get("/api/me").header("Authorization", owner)).andExpect(jsonPath("$.tier").value(4));
    }

    @Test
    @DisplayName("A verified student distance claim moves the student to tier 2")
    void testStudentDistanceTier() throws Exception {
        String owner = register(UserGroup.STUDENT);
        String claim = JsonPath.read(declare(owner, "DISTANCE_OVER_3_KM").andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(), "$.id");
        String manager = api.bearer(api.user(Role.CLIENT_MANAGER));

        decide(manager, claim, "VERIFIED", null).andExpect(status().isOk());
        mvc.perform(get("/api/me").header("Authorization", owner)).andExpect(jsonPath("$.tier").value(2));
    }

    @Test
    @DisplayName("The client manager sees the pending declarations with their claimant")
    void testPendingDeclarations() throws Exception {
        String owner = register(UserGroup.STUDENT);
        String claim = JsonPath.read(declare(owner, "SOCIAL_SUPPORT_GRANT").andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(), "$.id");
        AppUser manager = api.user(Role.CLIENT_MANAGER);

        String body = mvc.perform(get("/api/client/priority-claims").header("Authorization", api.bearer(manager)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        java.util.List<Map<String, Object>> pending = JsonPath.read(body, "$[?(@.id == '" + claim + "')]");
        assertThat(pending).hasSize(1);
        assertThat(pending.get(0)).containsEntry("criterion", "SOCIAL_SUPPORT_GRANT")
            .containsEntry("status", "PENDING")
            .containsEntry("claimantName", "Priority Tester")
            .containsEntry("claimantEmail", lastRegisteredEmail);
        // The owner's own profile still carries no claimant of its own (BR-03): only the review queue names them.
        mvc.perform(get("/api/me").header("Authorization", owner))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.claims[0].claimantName").doesNotExist());
    }

    @Test
    @DisplayName("A rejection needs a reason before the claim changes")
    void testRejectionRequiresReason() throws Exception {
        String owner = register(UserGroup.STUDENT);
        String claim = JsonPath.read(declare(owner, "REDUCED_MOBILITY").andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(), "$.id");
        String manager = api.bearer(api.user(Role.CLIENT_MANAGER));

        decide(manager, claim, "REJECTED", null)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("rejection reason required"));
        decide(manager, claim, "REJECTED", "no supporting document")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("REJECTED"))
            .andExpect(jsonPath("$.decisionReason").value("no supporting document"));

        mvc.perform(get("/api/me").header("Authorization", owner))
            .andExpect(jsonPath("$.tier").value(3))
            .andExpect(jsonPath("$.claims[0].status").value("REJECTED"));
    }

    @Test
    @DisplayName("A claim that is no longer pending cannot be decided again")
    void testClaimDecidedOnce() throws Exception {
        String owner = register(UserGroup.STUDENT);
        String claim = JsonPath.read(declare(owner, "REDUCED_MOBILITY").andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(), "$.id");
        String manager = api.bearer(api.user(Role.CLIENT_MANAGER));

        decide(manager, claim, "VERIFIED", null).andExpect(status().isOk());
        decide(manager, claim, "REJECTED", "changed my mind")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("claim already decided"));
    }

    @Test
    @DisplayName("A rejected criterion is declared again in a new pending claim, and the rejection stays on record")
    void testRejectedCriterionCanBeDeclaredAgain() throws Exception {
        String owner = register(UserGroup.STUDENT);
        String rejected = JsonPath.read(declare(owner, "REDUCED_MOBILITY").andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(), "$.id");
        String manager = api.bearer(api.user(Role.CLIENT_MANAGER));
        decide(manager, rejected, "REJECTED", "no supporting document").andExpect(status().isOk());

        String again = JsonPath.read(declare(owner, "REDUCED_MOBILITY")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PENDING"))
            .andExpect(jsonPath("$.decidedAt").doesNotExist())
            .andExpect(jsonPath("$.decisionReason").doesNotExist())
            .andReturn().getResponse().getContentAsString(), "$.id");
        assertThat(again).isNotEqualTo(rejected);

        String profile = mvc.perform(get("/api/me").header("Authorization", owner))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.tier").value(3))
            .andExpect(jsonPath("$.claims.length()").value(2))
            .andReturn().getResponse().getContentAsString();
        java.util.List<Map<String, Object>> history = JsonPath.read(profile, "$.claims[*]");
        assertThat(history).filteredOn(claim -> "REJECTED".equals(claim.get("status"))).singleElement()
            .satisfies(claim -> assertThat(claim).containsEntry("id", rejected)
                .containsEntry("decisionReason", "no supporting document")
                .containsKey("decidedAt"));
        assertThat(history).filteredOn(claim -> "PENDING".equals(claim.get("status"))).singleElement()
            .satisfies(claim -> assertThat(claim).containsEntry("id", again));
    }

    @Test
    @DisplayName("A verified criterion cannot be declared again")
    void testVerifiedCriterionCannotBeDeclaredAgain() throws Exception {
        String owner = register(UserGroup.STUDENT);
        String claim = JsonPath.read(declare(owner, "REDUCED_MOBILITY").andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(), "$.id");
        String manager = api.bearer(api.user(Role.CLIENT_MANAGER));
        decide(manager, claim, "VERIFIED", null).andExpect(status().isOk());

        declare(owner, "REDUCED_MOBILITY")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("criterion already declared"));
    }

    @Test
    @DisplayName("A pending claim has no decision yet and cannot be decided as pending")
    void testPendingIsNotADecision() throws Exception {
        String owner = register(UserGroup.STUDENT);
        String claim = JsonPath.read(declare(owner, "REDUCED_MOBILITY").andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(), "$.id");
        String manager = api.bearer(api.user(Role.CLIENT_MANAGER));

        decide(manager, claim, "PENDING", null)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("invalid decision"));
    }

    @Test
    @DisplayName("An unknown claim is a 404 for the client manager")
    void testUnknownClaim() throws Exception {
        String manager = api.bearer(api.user(Role.CLIENT_MANAGER));
        decide(manager, UUID.randomUUID().toString(), "VERIFIED", null).andExpect(status().isNotFound());
    }

    @ParameterizedTest(name = "{0} reading the pending claims -> {1}")
    @DisplayName("Only the client manager reads the claims; every other role is refused, the admin included (BR-03)")
    @CsvSource({"END_USER, 403, 403", "OPERATOR, 403, 403", "TECHNICIAN, 403, 403",
        "CLIENT_MANAGER, 200, 404", "ADMIN, 403, 403"})
    void testClaimsVisibility(Role role, int listStatus, int decisionStatus) throws Exception {
        AppUser user = api.user(role);
        mvc.perform(get("/api/client/priority-claims").header("Authorization", api.bearer(user)))
            .andExpect(status().is(listStatus));
        // The role is allowed through to the service, which finds no such claim: 404 proves it was not a 403.
        mvc.perform(post("/api/client/priority-claims/" + UUID.randomUUID() + "/decision")
                .header("Authorization", api.bearer(user)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"decision\":\"VERIFIED\"}"))
            .andExpect(status().is(decisionStatus));
    }

    @Test
    @DisplayName("An admin cannot read or decide a real claim: the criterion is health data (BR-03)")
    void testAdminCannotSeeTheClaims() throws Exception {
        String owner = register(UserGroup.STUDENT);
        String claim = JsonPath.read(declare(owner, "REDUCED_MOBILITY").andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(), "$.id");
        String admin = api.bearer(api.user(Role.ADMIN));

        mvc.perform(get("/api/client/priority-claims").header("Authorization", admin))
            .andExpect(status().isForbidden());
        decide(admin, claim, "VERIFIED", null).andExpect(status().isForbidden());

        // The claim is untouched, so the client manager still decides it.
        String manager = api.bearer(api.user(Role.CLIENT_MANAGER));
        decide(manager, claim, "VERIFIED", null).andExpect(status().isOk());
    }

    @Test
    @DisplayName("An end user cannot read the review queue and only ever sees their own empty profile")
    void testEndUserCannotReadTheReviewQueue() throws Exception {
        String owner = register(UserGroup.STUDENT);
        declare(owner, "REDUCED_MOBILITY").andExpect(status().isCreated());
        String other = register(UserGroup.STUDENT);

        mvc.perform(get("/api/client/priority-claims").header("Authorization", other))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/me").header("Authorization", other))
            .andExpect(jsonPath("$.claims").isEmpty());
    }

    private ResultActions declare(String token, String criterion) throws Exception {
        return mvc.perform(post("/api/me/priority-claims").header("Authorization", token)
            .contentType(MediaType.APPLICATION_JSON).content("{\"criterion\":\"" + criterion + "\"}"));
    }

    private ResultActions decide(String manager, String claim, String decision,
            String reason) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("decision", decision);
        if (reason != null) {
            body.put("reason", reason);
        }
        return mvc.perform(post("/api/client/priority-claims/" + claim + "/decision")
            .header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
            .content(mapper.writeValueAsString(body)));
    }

    /** Registers through the API and returns the bearer token; a null group omits the field (defaults to student). */
    private String register(UserGroup group) throws Exception {
        String email = ApiFixture.unique("priority").toLowerCase(Locale.ROOT) + "@uvs.example";
        lastRegisteredEmail = email;
        Map<String, Object> body = new HashMap<>();
        body.put("email", email);
        body.put("fullName", "Priority Tester");
        body.put("password", PASSWORD);
        if (group != null) {
            body.put("group", group.name());
        }
        String response = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(body)))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(response, "$.token");
    }
}
