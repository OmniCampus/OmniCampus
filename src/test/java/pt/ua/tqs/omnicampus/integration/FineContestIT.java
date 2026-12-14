package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;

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
import pt.ua.tqs.omnicampus.payments.application.FineService;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts;
import pt.ua.tqs.omnicampus.payments.application.PaymentService;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** Contesting a fine and deciding on it (SCRUM-63, BR-24), through the API, against PostgreSQL. */
@Import(RecordingGatewayConfig.class)
class FineContestIT extends AbstractOmniCampusIT {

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
    private PaymentService payments;

    @Autowired
    private FineService fineService;

    private ApiFixture api;
    private AppUser rider;
    private AppUser manager;

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
        rider = api.endUser();
        manager = api.user(Role.CLIENT_MANAGER);
    }

    private void registerCard(String token) throws Exception {
        mvc.perform(put("/api/me/payment-card").header("Authorization", api.bearer(rider))
                .contentType(MediaType.APPLICATION_JSON).content("{\"cardToken\":\"%s\"}".formatted(token)))
            .andExpect(status().isNoContent());
    }

    /** An overtime fine of 1.50 EUR (BR-19), charged at once when a card is registered; returns its id. */
    private String fine() throws Exception {
        String ride = api.rideOf(rider);
        jdbc.update("UPDATE rides SET started_at = now() - interval '3 hours', due_at = now() - interval '40 minutes' "
            + "WHERE id = ?", ride);
        api.endRide(rider, ride, api.terminal(10)).andExpect(status().isOk());
        return JsonPath.read(fines().andReturn().getResponse().getContentAsString(), "$[0].id");
    }

    private ResultActions fines() throws Exception {
        return mvc.perform(get("/api/fines").header("Authorization", api.bearer(rider))).andExpect(status().isOk());
    }

    private ResultActions contest(AppUser user, String fine, String body) throws Exception {
        return mvc.perform(post("/api/fines/" + fine + "/contest").header("Authorization", api.bearer(user))
            .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions contest(String fine) throws Exception {
        return contest(rider, fine, "{\"reason\":\"the dock was full\"}");
    }

    private ResultActions decide(AppUser user, String fine, boolean accepted) throws Exception {
        return mvc.perform(post("/api/fines/" + fine + "/contest/decision").header("Authorization", api.bearer(user))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"accepted\":%s,\"reply\":\"we checked the dock\"}".formatted(accepted)));
    }

    private ResultActions queue(AppUser user) throws Exception {
        return mvc.perform(get("/api/fines/contests").header("Authorization", api.bearer(user)));
    }

    private List<String> refundStatuses(String fine) {
        return jdbc.queryForList("SELECT status FROM payments WHERE fine_id = ? AND kind = 'REFUND' ORDER BY created_at",
            String.class, fine);
    }

    @Test
    @DisplayName("AC1: a fine is contested once, with a reason, and reaches the client manager's queue")
    void testContest() throws Exception {
        String fine = fine();
        fines().andExpect(jsonPath("$[0].contestable").value(true)).andExpect(jsonPath("$[0].contest").isEmpty());

        contest(fine).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CONTESTED"))
            .andExpect(jsonPath("$.contest.status").value("PENDING"))
            .andExpect(jsonPath("$.contest.reason").value("the dock was full"));

        fines().andExpect(jsonPath("$[0].contestable").value(false)).andExpect(jsonPath("$[0].payable").value(false));
        queue(manager).andExpect(status().isOk()).andExpect(jsonPath("$[*].id").value(hasItem(fine)));
        contest(fine).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("fine was already contested"));
    }

    @Test
    @DisplayName("When the client manager widens the window to 10 days, a fine of 8 days ago is contested (BR-24, BR-33)")
    void testChangedWindow() throws Exception {
        String fine = fine();
        jdbc.update("UPDATE fines SET created_at = now() - interval '8 days' WHERE id = ?", fine);
        fines().andExpect(jsonPath("$[0].contestable").value(false));
        try {
            jdbc.update("INSERT INTO rule_overrides (rule_key, value) VALUES ('contest-window', '10')");
            fines().andExpect(jsonPath("$[0].contestable").value(true));
            contest(fine).andExpect(status().isOk());
        } finally {
            jdbc.update("DELETE FROM rule_overrides WHERE rule_key = 'contest-window'");
        }
    }

    @Test
    @DisplayName("AC1: after 7 days the contest is refused")
    void testTooLate() throws Exception {
        String fine = fine();
        jdbc.update("UPDATE fines SET created_at = now() - interval '7 days 1 minute' WHERE id = ?", fine);

        contest(fine).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("fine can no longer be contested"));
        fines().andExpect(jsonPath("$[0].status").value("UNPAID")).andExpect(jsonPath("$[0].contestable").value(false));
    }

    @Test
    @DisplayName("AC1: the reason is required and short")
    void testReason() throws Exception {
        String fine = fine();

        contest(rider, fine, "{\"reason\":\" \"}").andExpect(status().isBadRequest());
        contest(rider, fine, "{\"reason\":\"%s\"}".formatted("x".repeat(256))).andExpect(status().isBadRequest());
        contest(rider, fine, "{\"reason\":\"%s\"}".formatted("x".repeat(255))).andExpect(status().isOk());
    }

    @Test
    @DisplayName("AC2: a contested fine neither blocks its user nor is charged by the sweep; rejected, it does both again")
    void testDoesNotBlock() throws Exception {
        String fine = fine();
        registerCard("tok_visa");
        String bike = api.availableBike();
        api.startRide(rider, bike).andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("unpaid fines"));
        contest(fine).andExpect(status().isOk());

        payments.chargeOutstandingFines();
        assertThat(gateway.charges(PaymentAttempts.fineKey(fine, 0))).isEmpty();
        mvc.perform(post("/api/fines/" + fine + "/payment").header("Authorization", api.bearer(rider)))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("fine is under review"));
        api.startRide(rider, bike).andExpect(status().isCreated());

        decide(manager, fine, false).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UNPAID"))
            .andExpect(jsonPath("$.contest.status").value("REJECTED"))
            .andExpect(jsonPath("$.contest.reply").value("we checked the dock"));
        payments.chargeOutstandingFines();
        fines().andExpect(jsonPath("$[0].status").value("PAID"));
    }

    @Test
    @DisplayName("AC3: accepting the contest of an unpaid fine cancels it, without any refund")
    void testAcceptUnpaid() throws Exception {
        String fine = fine();
        contest(fine).andExpect(status().isOk());

        decide(manager, fine, true).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"))
            .andExpect(jsonPath("$.contest.status").value("ACCEPTED"));

        assertThat(refundStatuses(fine)).isEmpty();
        queue(manager).andExpect(jsonPath("$[*].id").value(not(hasItem(fine))));
        decide(manager, fine, false).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("fine has no contest to decide"));
        api.startRide(rider, api.availableBike()).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("AC3: accepting the contest of a paid fine refunds its amount once (BR-25)")
    void testAcceptPaid() throws Exception {
        registerCard("tok_visa");
        String fine = fine();
        contest(fine).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));

        decide(manager, fine, true).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REFUNDED"));
        decide(manager, fine, true).andExpect(status().isConflict());

        assertThat(gateway.refunds(PaymentAttempts.fineRefundKey(fine, 0))).singleElement()
            .satisfies(refund -> assertThat(refund.amount()).isEqualByComparingTo("1.50"));
        assertThat(refundStatuses(fine)).containsExactly("AUTHORISED");
    }

    @Test
    @DisplayName("A declined refund keeps the contest pending, so it can be accepted again")
    void testRefundDeclined() throws Exception {
        registerCard("tok_visa");
        String fine = fine();
        contest(fine).andExpect(status().isOk());
        registerCard("tok_declined");

        decide(manager, fine, true).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("fine refund declined"));
        fines().andExpect(jsonPath("$[0].status").value("PAID"))
            .andExpect(jsonPath("$[0].contest.status").value("PENDING"));

        registerCard("tok_visa");
        decide(manager, fine, true).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REFUNDED"));
        assertThat(refundStatuses(fine)).containsExactly("DECLINED", "AUTHORISED");
    }

    @Test
    @DisplayName("A refund without an answer may have been made: the contest cannot be rejected, and accepting again "
        + "asks for its status instead of refunding twice (BR-25)")
    void testRefundWithoutAnswer() throws Exception {
        registerCard("tok_visa");
        String fine = fine();
        contest(fine).andExpect(status().isOk());
        registerCard("tok_timeout_once");

        decide(manager, fine, true).andExpect(status().isServiceUnavailable());
        decide(manager, fine, false).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("a refund of this fine is in progress, accept the contest again"));
        decide(manager, fine, true).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REFUNDED"));

        assertThat(gateway.refunds(PaymentAttempts.fineRefundKey(fine, 0))).hasSize(1);
        assertThat(refundStatuses(fine)).containsExactly("AUTHORISED");
    }

    @Test
    @DisplayName("A fine whose charge got no answer is contested only once the charge is known (BR-25)")
    void testChargeInProgress() throws Exception {
        registerCard("tok_timeout_once");
        String fine = fine();

        contest(fine).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("a payment of this fine is in progress, try again later"));
        payments.chargeOutstandingFines();

        contest(fine).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));
    }

    @Test
    @DisplayName("What a late return took from the deposit still counts after its contest refunded it to the card")
    void testLateReturnNotGivenBackTwice() throws Exception {
        String planId = closedPlanWithLateFine();

        assertThat(fineService.lateReturnTakenFrom(planId)).isEqualByComparingTo(new BigDecimal("6.00"));
        String fine = jdbc.queryForObject("SELECT id FROM fines WHERE plan_id = ?", String.class, planId);
        registerCard("tok_visa");
        contest(fine).andExpect(status().isOk());
        decide(manager, fine, true).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REFUNDED"));

        assertThat(fineService.lateReturnTakenFrom(planId)).isEqualByComparingTo(new BigDecimal("6.00"));
    }

    @Test
    @DisplayName("A late return under review is still taken from the deposit when the plan closes (BR-20)")
    void testLateReturnUnderReviewIsTakenFromTheDeposit() throws Exception {
        String planId = closedPlanWithLateFine();
        String fine = jdbc.queryForObject("SELECT id FROM fines WHERE plan_id = ?", String.class, planId);
        jdbc.update("UPDATE fines SET status = 'UNPAID' WHERE id = ?", fine);
        contest(fine).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONTESTED"));

        assertThat(fineService.unpaidLateReturns(rider.getId())).extracting(Fine::getId).containsExactly(fine);
        fineService.recordLateReturn(planId, rider.getId(), 4, new BigDecimal("8.00"));

        fines().andExpect(jsonPath("$[0].amount").value(8.00)).andExpect(jsonPath("$[0].status").value("CONTESTED"));
    }

    /** A closed plan of the rider whose late-return fine of 6.00 EUR was taken from the deposit (BR-20). */
    private String closedPlanWithLateFine() throws Exception {
        String planId = ApiFixture.unique("plan");
        jdbc.update("INSERT INTO rental_plans (id, user_id, bike_id, plan_type, start_date, end_date, price,"
            + " deposit_amount, deposit_status, status, created_at) VALUES (?, ?, ?, 'MONTH', current_date - 40,"
            + " current_date - 10, 20.00, 50.00, 'HELD', 'CLOSED', now())", planId, rider.getId(),
            api.bike(api.terminal(10), "PLAN"));
        jdbc.update("INSERT INTO fines (id, user_id, type, amount, reason, plan_id, status, created_at)"
            + " VALUES (?, ?, 'LATE_RETURN', 6.00, 'late return of 3 days', ?, 'PAID', now())",
            ApiFixture.unique("fine"), rider.getId(), planId);
        return planId;
    }

    @Test
    @DisplayName("Contesting: 401 anonymous, 403 another user's fine, 404 an unknown one (BR-02)")
    void testContestAccess() throws Exception {
        String fine = fine();

        mvc.perform(post("/api/fines/" + fine + "/contest").contentType(MediaType.APPLICATION_JSON)
            .content("{\"reason\":\"x\"}")).andExpect(status().isUnauthorized());
        contest(api.endUser(), fine, "{\"reason\":\"x\"}").andExpect(status().isForbidden());
        contest(rider, "no-such-fine", "{\"reason\":\"x\"}").andExpect(status().isNotFound());
        fines().andExpect(jsonPath("$[0].status").value("UNPAID"));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Only the client manager sees and decides contests: any other role, the admin too, is 403 (BR-24)")
    @EnumSource(value = Role.class, names = "CLIENT_MANAGER", mode = EnumSource.Mode.EXCLUDE)
    void testOnlyTheManagerDecides(Role role) throws Exception {
        String fine = fine();
        contest(fine).andExpect(status().isOk());
        AppUser other = api.user(role);

        queue(other).andExpect(status().isForbidden());
        decide(other, fine, true).andExpect(status().isForbidden());

        mvc.perform(get("/api/fines/contests")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/fines/" + fine + "/contest/decision")).andExpect(status().isUnauthorized());
        fines().andExpect(jsonPath("$[0].status").value("CONTESTED"));
    }

    @Test
    @DisplayName("A decision needs its verdict and a reply, and an unknown fine is 404")
    void testDecisionValidation() throws Exception {
        String fine = fine();
        contest(fine).andExpect(status().isOk());

        for (String body : List.of("{\"accepted\":true}", "{\"reply\":\"ok\"}", "{\"accepted\":true,\"reply\":\" \"}")) {
            mvc.perform(post("/api/fines/" + fine + "/contest/decision").header("Authorization", api.bearer(manager))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        }
        decide(manager, "no-such-fine", true).andExpect(status().isNotFound());
        fines().andExpect(jsonPath("$[0].status").value("CONTESTED"));
    }
}
