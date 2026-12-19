package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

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
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/**
 * Renewing a plan through the REST API (SCRUM-53, BR-15): only in its last 7 days, only when nobody with a higher
 * priority waits for the bike type, charged at the new price through the gateway (BR-25), and only by its holder.
 */
@Import(RecordingGatewayConfig.class)
class PlanRenewalIT extends AbstractOmniCampusIT {

    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");
    private static final String TYPE = "E_BIKE";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private RecordingPaymentGateway gateway;

    private ApiFixture api;

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
    }

    /** A paid MONTH plan of an e-bike, which ends in {@code daysLeft} days counting today; returns the plan id. */
    private String paidPlan(AppUser holder, int daysLeft) throws Exception {
        cardOf(holder, "tok_visa").andExpect(status().isNoContent());
        api.freePlanBike(TYPE);
        String plan = JsonPath.read(api.subscribe(holder, "MONTH", TYPE)
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(), "$.plan.id");
        mvc.perform(post("/api/plans/" + plan + "/payment").header("Authorization", api.bearer(holder)))
            .andExpect(status().isOk());
        LocalDate end = today().plusDays(daysLeft - 1L);
        jdbc.update("UPDATE rental_plans SET start_date = ?, end_date = ? WHERE id = ?", end.minusDays(29), end, plan);
        return plan;
    }

    private static LocalDate today() {
        return LocalDate.now(CAMPUS);
    }

    private ResultActions cardOf(AppUser user, String token) throws Exception {
        return mvc.perform(put("/api/me/payment-card").header("Authorization", api.bearer(user))
            .contentType(MediaType.APPLICATION_JSON).content("{\"cardToken\":\"%s\"}".formatted(token)));
    }

    private ResultActions renew(AppUser user, String plan) throws Exception {
        return mvc.perform(post("/api/plans/" + plan + "/renewal").header("Authorization", api.bearer(user)));
    }

    private LocalDate endOf(String plan) {
        return jdbc.queryForObject("SELECT end_date FROM rental_plans WHERE id = ?", LocalDate.class, plan);
    }

    /** A request waiting for the type with this tier, as the waiting list stores it (SCRUM-55). */
    private void waitingApplicant(int tier) {
        jdbc.update("INSERT INTO waiting_list_requests (id, user_id, plan_type, bike_type, status, requested_at,"
            + " priority_tier) VALUES (?, ?, 'MONTH', ?, 'WAITING', now(), ?)", ApiFixture.unique("wait"),
            api.endUser().getId(), TYPE, tier);
    }

    @Test
    @DisplayName("A renewal in the last 7 days charges the month price once and moves the end by a month (BR-15, BR-25)")
    void testRenewal() throws Exception {
        AppUser holder = api.endUser();
        String plan = paidPlan(holder, 3);
        LocalDate end = endOf(plan);

        mvc.perform(get("/api/plans").header("Authorization", api.bearer(holder)))
            .andExpect(jsonPath("$[0].canRenew").value(true));
        renew(holder, plan).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ACTIVE"))
            .andExpect(jsonPath("$.canRenew").value(false))
            .andExpect(jsonPath("$.price").value(15.00))
            .andExpect(jsonPath("$.depositStatus").value("HELD"));

        LocalDate renewed = endOf(plan);
        assertThat(ChronoUnit.DAYS.between(end, renewed)).isEqualTo(30);
        assertThat(gateway.charges("renewal-plan-" + plan + "-0")).singleElement()
            .satisfies(charge -> assertThat(charge.amount()).isEqualByComparingTo("15.00"));
        // The renewed plan is out of the renewal window again: a second renewal is refused and not charged.
        renew(holder, plan).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("plan can be renewed only in its last 7 days"));
        assertThat(endOf(plan)).isEqualTo(renewed);
    }

    @Test
    @DisplayName("A plan with 8 days left is not renewed, and nothing is charged (BR-15, boundary)")
    void testTooEarly() throws Exception {
        AppUser holder = api.endUser();
        String plan = paidPlan(holder, 8);
        LocalDate end = endOf(plan);

        renew(holder, plan).andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("plan can be renewed only in its last 7 days"));

        assertThat(endOf(plan)).isEqualTo(end);
        assertThat(gateway.charges("renewal-plan-" + plan + "-0")).isEmpty();
    }

    @Test
    @DisplayName("When the client manager widens the window to 10 days, a plan with 8 days left is renewed (BR-15, BR-33)")
    void testChangedWindow() throws Exception {
        AppUser holder = api.endUser();
        String plan = paidPlan(holder, 8);
        LocalDate end = endOf(plan);
        try {
            jdbc.update("INSERT INTO rule_overrides (rule_key, value) VALUES ('renewal-window', '10')");
            mvc.perform(get("/api/plans").header("Authorization", api.bearer(holder)))
                .andExpect(jsonPath("$[0].canRenew").value(true));
            renew(holder, plan).andExpect(status().isOk());
            assertThat(endOf(plan)).isAfter(end);
        } finally {
            jdbc.update("DELETE FROM rule_overrides WHERE rule_key = 'renewal-window'");
        }
    }

    @Test
    @DisplayName("A tier 1 applicant waiting for the type stops the renewal of a tier 3 holder; a tier 3 one does not")
    void testHigherPriorityWaiting() throws Exception {
        AppUser holder = api.endUser();
        String plan = paidPlan(holder, 3);
        LocalDate end = endOf(plan);
        try {
            waitingApplicant(1);
            renew(holder, plan).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("an applicant with a higher priority is waiting for this bike type"));
            assertThat(endOf(plan)).isEqualTo(end);
            assertThat(gateway.charges("renewal-plan-" + plan + "-0")).isEmpty();

            api.emptyWaitingList(TYPE);
            waitingApplicant(3);
            renew(holder, plan).andExpect(status().isOk());
            assertThat(endOf(plan)).isAfter(end);
        } finally {
            api.emptyWaitingList(TYPE);
        }
    }

    @Test
    @DisplayName("A declined renewal leaves the plan ending on its day, so it can be tried again (BR-15)")
    void testDeclined() throws Exception {
        AppUser holder = api.endUser();
        String plan = paidPlan(holder, 3);
        LocalDate end = endOf(plan);
        cardOf(holder, "tok_declined").andExpect(status().isNoContent());

        renew(holder, plan).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("payment declined"));

        assertThat(endOf(plan)).isEqualTo(end);
        mvc.perform(get("/api/plans").header("Authorization", api.bearer(holder)))
            .andExpect(jsonPath("$[0].status").value("ACTIVE"));
    }

    @Test
    @DisplayName("Renewing another user's plan is 403, an unknown plan 404, and without a token 401")
    void testAccess() throws Exception {
        AppUser holder = api.endUser();
        String plan = paidPlan(holder, 3);
        LocalDate end = endOf(plan);

        renew(api.endUser(), plan).andExpect(status().isForbidden());
        renew(holder, "no-such-plan").andExpect(status().isNotFound());
        mvc.perform(post("/api/plans/" + plan + "/renewal")).andExpect(status().isUnauthorized());

        assertThat(endOf(plan)).isEqualTo(end);
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Only end users renew their plans: any other role is 403")
    @EnumSource(value = Role.class, names = "END_USER", mode = EnumSource.Mode.EXCLUDE)
    void testOtherRoles(Role role) throws Exception {
        renew(api.user(role), "any-plan").andExpect(status().isForbidden());
    }
}
