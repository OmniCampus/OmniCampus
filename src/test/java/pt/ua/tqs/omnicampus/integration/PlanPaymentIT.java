package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.plans.application.PlanPaymentExpiryJob;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/**
 * Paying a plan and its deposit (SCRUM-52, BR-14, BR-25) through the API and the simulated payment gateway, against
 * PostgreSQL: one authorisation of the price and the deposit, and the deposit returned when the plan closes.
 */
@Import(RecordingGatewayConfig.class)
class PlanPaymentIT extends AbstractOmniCampusIT {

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

    @Autowired
    private PlanPaymentExpiryJob expiryJob;

    private ApiFixture api;

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
    }

    private ResultActions registerCard(AppUser user, String token) throws Exception {
        return mvc.perform(put("/api/me/payment-card").header("Authorization", api.bearer(user))
            .contentType(MediaType.APPLICATION_JSON).content("{\"cardToken\":\"%s\"}".formatted(token)));
    }

    /** Subscribes to a SEMESTER plan of a free e-bike with the card of the gateway; returns the plan id. */
    private String subscribe(AppUser user, String card) throws Exception {
        registerCard(user, card).andExpect(status().isNoContent());
        api.freePlanBike("E_BIKE");
        return JsonPath.read(api.subscribe(user, "SEMESTER", "E_BIKE")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.outcome").value("PENDING_PAYMENT"))
            .andReturn().getResponse().getContentAsString(), "$.plan.id");
    }

    private ResultActions pay(AppUser user, String plan) throws Exception {
        return mvc.perform(post("/api/plans/" + plan + "/payment").header("Authorization", api.bearer(user)));
    }

    private ResultActions close(AppUser user, String plan) throws Exception {
        return mvc.perform(post("/api/plans/" + plan + "/close").header("Authorization", api.bearer(user)));
    }

    /** The operator inspects the returned bike of the plan and finds no damage (SCRUM-60). */
    private ResultActions inspect(String plan) throws Exception {
        return mvc.perform(post("/api/bikes/" + bikeOf(plan) + "/inspection").header("Authorization", api.operator())
            .contentType(MediaType.APPLICATION_JSON).content("{\"damage\":[]}"));
    }

    private ResultActions plans(AppUser user) throws Exception {
        return mvc.perform(get("/api/plans").header("Authorization", api.bearer(user)));
    }

    private String chargeKey(String plan) {
        return "plan-" + plan + "-0";
    }

    @Test
    @DisplayName("One charge of the price and the deposit activates the plan and holds the deposit (BR-14)")
    void testPaymentAuthorised() throws Exception {
        AppUser holder = api.endUser();
        String plan = subscribe(holder, "tok_visa");

        plans(holder).andExpect(jsonPath("$[0].price").value(60.00))
            .andExpect(jsonPath("$[0].depositAmount").value(50.00))
            .andExpect(jsonPath("$[0].depositStatus").doesNotExist());

        pay(holder, plan).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ACTIVE"))
            .andExpect(jsonPath("$.depositAmount").value(50.00))
            .andExpect(jsonPath("$.depositStatus").value("HELD"));

        assertThat(gateway.charges(chargeKey(plan))).singleElement()
            .satisfies(charge -> assertThat(charge.amount()).isEqualByComparingTo("110.00"));
        assertThat(payment(plan)).containsEntry("kind", "CHARGE").containsEntry("status", "AUTHORISED")
            .containsEntry("payment_method", "tok_visa");
        assertThat(paymentAmount(plan)).isEqualByComparingTo("110.00");
    }

    @Test
    @DisplayName("Paying an already active plan is refused, so the plan is never charged twice (BR-14, BR-25)")
    void testOneChargeOnly() throws Exception {
        AppUser holder = api.endUser();
        String plan = subscribe(holder, "tok_visa");
        pay(holder, plan).andExpect(status().isOk());

        pay(holder, plan).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("plan is not awaiting payment"));

        assertThat(gateway.charges(chargeKey(plan))).hasSize(1);
    }

    @Test
    @DisplayName("Paying a plan past its deadline expires it and frees its bike (BR-14)")
    void testPayAfterPaymentDeadlineExpiresPlan() throws Exception {
        AppUser holder = api.endUser();
        String plan = subscribe(holder, "tok_visa");
        String bike = jdbc.queryForObject("SELECT bike_id FROM rental_plans WHERE id = ?", String.class, plan);
        jdbc.update("UPDATE rental_plans SET payment_expires_at = now() - interval '1 minute' WHERE id = ?", plan);

        pay(holder, plan)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("plan is not awaiting payment"));

        assertThat(jdbc.queryForObject("SELECT status FROM rental_plans WHERE id = ?", String.class, plan))
            .isEqualTo("EXPIRED");
        assertThat(api.bikeState(bike)).isEqualTo("AVAILABLE");
    }

    @Test
    @DisplayName("A declined payment leaves the plan waiting and its bike reserved for the holder (BR-14)")
    void testPaymentDeclined() throws Exception {
        AppUser holder = api.endUser();
        String plan = subscribe(holder, "tok_declined");

        pay(holder, plan).andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("payment declined"));

        plans(holder).andExpect(jsonPath("$[0].status").value("PENDING_PAYMENT"))
            .andExpect(jsonPath("$[0].depositStatus").doesNotExist());
        String bike = JsonPath.read(plans(holder).andReturn().getResponse().getContentAsString(), "$[0].bikeId");
        assertThat(api.bikeState(bike)).isEqualTo("RESERVED");
        assertThat(payment(plan)).containsEntry("status", "DECLINED");
    }

    @Test
    @DisplayName("After the gateway did not answer, paying again asks for the status of the same key: one charge (BR-25)")
    void testRetryAfterNoAnswer() throws Exception {
        AppUser holder = api.endUser();
        String plan = subscribe(holder, "tok_timeout_once");

        pay(holder, plan).andExpect(status().isServiceUnavailable())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("payment gateway did not answer, try again later"));
        plans(holder).andExpect(jsonPath("$[0].status").value("PENDING_PAYMENT"));

        pay(holder, plan).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));

        assertThat(gateway.charges(chargeKey(plan))).hasSize(1);
        assertThat(gateway.statuses(chargeKey(plan))).hasSize(1);
        assertThat(paymentsOf(plan)).hasSize(1);
        assertThat(payment(plan)).containsEntry("status", "AUTHORISED");
    }

    @Test
    @DisplayName("Closing a plan holds the deposit; the inspection of the returned bike refunds it (BR-14, SCRUM-60)")
    void testDepositRefunded() throws Exception {
        AppUser holder = api.endUser();
        String plan = subscribe(holder, "tok_visa");
        pay(holder, plan).andExpect(status().isOk());
        jdbc.update("UPDATE rental_plans SET start_date = current_date - 40, end_date = current_date - 10 "
            + "WHERE id = ?", plan);

        close(holder, plan).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CLOSED"))
            .andExpect(jsonPath("$.depositStatus").value("HELD"));
        assertThat(gateway.refunds("refund-" + chargeKey(plan))).isEmpty();

        inspect(plan).andExpect(status().isOk()).andExpect(jsonPath("$.planId").value(plan))
            .andExpect(jsonPath("$.depositStatus").value("REFUNDED")).andExpect(jsonPath("$.fines").isEmpty());

        assertThat(gateway.refunds("refund-" + chargeKey(plan))).singleElement()
            .satisfies(refund -> assertThat(refund.amount()).isEqualByComparingTo("50.00"));
        assertThat(payment(plan, "REFUND")).containsEntry("status", "AUTHORISED");
        // The returned bike waits for the operator's inspection before it is offered again (SCRUM-53).
        assertThat(api.bikeState(bikeOf(plan))).isEqualTo("MAINTENANCE");
    }

    @Test
    @DisplayName("A plan ended early refunds the deposit after the inspection, never the price (BR-15)")
    void testCloseBeforeTheEnd() throws Exception {
        AppUser holder = api.endUser();
        String plan = subscribe(holder, "tok_visa");
        pay(holder, plan).andExpect(status().isOk());

        close(holder, plan).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CLOSED"))
            .andExpect(jsonPath("$.depositStatus").value("HELD"))
            .andExpect(jsonPath("$.price").value(60.00));
        inspect(plan).andExpect(status().isOk()).andExpect(jsonPath("$.depositStatus").value("REFUNDED"));

        assertThat(gateway.refunds("refund-" + chargeKey(plan))).singleElement()
            .satisfies(refund -> assertThat(refund.amount()).isEqualByComparingTo("50.00"));
        assertThat(paymentsOf(plan)).filteredOn(payment -> "REFUND".equals(payment.get("kind"))).hasSize(1);
        assertThat(api.bikeState(bikeOf(plan))).isEqualTo("MAINTENANCE");
    }

    @Test
    @DisplayName("A plan whose bike is in a ride is not closed: the bike must be docked first (SCRUM-53)")
    void testCloseDuringARide() throws Exception {
        AppUser holder = api.endUser();
        String plan = subscribe(holder, "tok_visa");
        pay(holder, plan).andExpect(status().isOk());
        api.startRide(holder, bikeOf(plan)).andExpect(status().isCreated());

        close(holder, plan).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("bike was not returned"));

        plans(holder).andExpect(jsonPath("$[0].status").value("ACTIVE"))
            .andExpect(jsonPath("$[0].depositStatus").value("HELD"));
        assertThat(api.bikeState(bikeOf(plan))).isEqualTo("IN_USE");
    }

    private String bikeOf(String plan) {
        return jdbc.queryForObject("SELECT bike_id FROM rental_plans WHERE id = ?", String.class, plan);
    }

    @Test
    @DisplayName("A plan is not held for a user with no card: the bike stays free (BR-14)")
    void testNoCard() throws Exception {
        AppUser holder = api.endUser();
        String bike = api.freePlanBike("E_BIKE");

        api.subscribe(holder, "SEMESTER", "E_BIKE").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("no payment card registered"));

        assertThat(api.bikeState(bike)).isEqualTo("AVAILABLE");
        plans(holder).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("Paying or closing another user's plan is 403, an unknown plan 404, and without a token 401")
    void testAccess() throws Exception {
        AppUser holder = api.endUser();
        String plan = subscribe(holder, "tok_visa");

        pay(api.endUser(), plan).andExpect(status().isForbidden());
        close(api.endUser(), plan).andExpect(status().isForbidden());
        pay(holder, "no-such-plan").andExpect(status().isNotFound());
        mvc.perform(post("/api/plans/" + plan + "/payment")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/plans/" + plan + "/close")).andExpect(status().isUnauthorized());
        plans(holder).andExpect(jsonPath("$[0].status").value("PENDING_PAYMENT"));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Only end users pay and close their plans: any other role is 403")
    @EnumSource(value = Role.class, names = "END_USER", mode = EnumSource.Mode.EXCLUDE)
    void testOtherRoles(Role role) throws Exception {
        AppUser staff = api.user(role);

        pay(staff, "any-plan").andExpect(status().isForbidden());
        close(staff, "any-plan").andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("The database keeps one holding plan per user, so a user never holds two bikes (BR-12, BR-14)")
    void testOneHoldingPlanPerUser() throws Exception {
        AppUser holder = api.endUser();
        subscribe(holder, "tok_visa");
        String other = api.freePlanBike("E_BIKE");
        String insert = "INSERT INTO rental_plans (id, user_id, bike_id, plan_type, start_date, end_date, price, "
            + "deposit_amount, status, created_at) VALUES (?, ?, ?, 'MONTH', current_date, current_date + 30, 15.00, "
            + "50.00, 'PENDING_PAYMENT', now())";

        assertThatThrownBy(() -> jdbc.update(insert, ApiFixture.unique("plan"), holder.getId(), other))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("The database keeps one authorised charge per plan, so a plan is never charged twice (BR-25)")
    void testOneAuthorisedChargePerPlan() throws Exception {
        AppUser holder = api.endUser();
        String plan = subscribe(holder, "tok_visa");
        pay(holder, plan).andExpect(status().isOk());
        String insert = "INSERT INTO payments (id, user_id, plan_id, amount, idempotency_key, kind, status, created_at) "
            + "VALUES (?, ?, ?, 110.00, ?, 'CHARGE', 'AUTHORISED', now())";

        assertThatThrownBy(() -> jdbc.update(insert, ApiFixture.unique("pay"), holder.getId(), plan,
            ApiFixture.unique("key"))).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("A payment always targets a fine or a plan (BR-25)")
    void testPaymentNeedsATarget() {
        String insert = "INSERT INTO payments (id, user_id, amount, idempotency_key, kind, status, created_at) "
            + "VALUES (?, ?, 1.50, ?, 'CHARGE', 'DECLINED', now())";

        assertThatThrownBy(() -> jdbc.update(insert, ApiFixture.unique("pay"), api.endUser().getId(),
            ApiFixture.unique("key"))).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("An unpaid plan past its deadline expires and frees its bike for the next user (BR-14)")
    void testUnpaidPlanExpires() throws Exception {
        AppUser holder = api.endUser();
        String plan = subscribe(holder, "tok_visa");
        jdbc.update("UPDATE rental_plans SET payment_expires_at = now() - interval '1 minute' WHERE id = ?", plan);

        // The sweep is global over the shared database, so its count says nothing about this plan: the status of the
        // plan and of its bike are what this test owns.
        expiryJob.expireUnpaidPlans();

        assertThat(jdbc.queryForObject("SELECT status FROM rental_plans WHERE id = ?", String.class, plan))
            .isEqualTo("EXPIRED");
        assertThat(jdbc.queryForObject("SELECT state FROM bikes WHERE id = "
            + "(SELECT bike_id FROM rental_plans WHERE id = ?)", String.class, plan)).isEqualTo("AVAILABLE");
    }

    @Test
    @DisplayName("A plan still within its payment deadline keeps its bike (BR-14)")
    void testPlanStillInTimeIsNotExpired() throws Exception {
        AppUser holder = api.endUser();
        String plan = subscribe(holder, "tok_visa");

        // The database is shared and the sweep is global: a count of zero would depend on every other class having
        // cleaned up. Sweeping and then reading this plan asserts the rule (BR-14) without that coupling.
        expiryJob.expireUnpaidPlans();

        assertThat(jdbc.queryForObject("SELECT status FROM rental_plans WHERE id = ?", String.class, plan))
            .isEqualTo("PENDING_PAYMENT");
        assertThat(api.bikeState(bikeOf(plan))).isEqualTo("RESERVED");
    }

    @Test
    @DisplayName("A 10.00 EUR late-return fine is taken from the 50.00 EUR deposit, so 40.00 EUR goes back (BR-20)")
    void testLateReturnTakenFromDeposit() throws Exception {
        AppUser holder = api.endUser();
        String plan = subscribe(holder, "tok_visa");
        pay(holder, plan).andExpect(status().isOk());
        jdbc.update("UPDATE rental_plans SET start_date = current_date - 40, end_date = current_date - 1 "
            + "WHERE id = ?", plan);
        jdbc.update("INSERT INTO fines (id, user_id, plan_id, type, amount, reason, status, created_at) "
            + "VALUES (?, ?, ?, 'LATE_RETURN', 10.00, 'late return of 5 days', 'UNPAID', now())",
            ApiFixture.unique("fine"), holder.getId(), plan);

        close(holder, plan).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"));
        inspect(plan).andExpect(status().isOk()).andExpect(jsonPath("$.depositRefund").value(40.00));

        assertThat(gateway.refunds("refund-plan-" + plan + "-0")).singleElement()
            .satisfies(refund -> assertThat(refund.amount()).isEqualByComparingTo("40.00"));
        assertThat(jdbc.queryForObject("SELECT status FROM fines WHERE user_id = ?", String.class, holder.getId()))
            .isEqualTo("PAID");
        assertThat(jdbc.queryForObject("SELECT deposit_status FROM rental_plans WHERE id = ?", String.class, plan))
            .isEqualTo("REFUNDED");
    }

    private Map<String, Object> payment(String plan) {
        return payment(plan, "CHARGE");
    }

    private Map<String, Object> payment(String plan, String kind) {
        return jdbc.queryForMap("SELECT kind, status, payment_method FROM payments WHERE plan_id = ? AND kind = ?",
            plan, kind);
    }

    private BigDecimal paymentAmount(String plan) {
        return jdbc.queryForObject("SELECT amount FROM payments WHERE plan_id = ? AND kind = 'CHARGE'",
            BigDecimal.class, plan);
    }

    private List<Map<String, Object>> paymentsOf(String plan) {
        return jdbc.queryForList("SELECT kind, status FROM payments WHERE plan_id = ?", plan);
    }
}
