package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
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
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts;
import pt.ua.tqs.omnicampus.payments.application.PaymentService;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** Paying fines (SCRUM-61, BR-25) through the API and the simulated payment gateway, against PostgreSQL. */
@Import(RecordingGatewayConfig.class)
class PaymentIT extends AbstractOmniCampusIT {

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

    private ApiFixture api;
    private AppUser rider;

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
        rider = api.endUser();
    }

    private ResultActions registerCard(AppUser user, String token) throws Exception {
        return mvc.perform(put("/api/me/payment-card").header("Authorization", api.bearer(user))
            .contentType(MediaType.APPLICATION_JSON).content("{\"cardToken\":\"%s\"}".formatted(token)));
    }

    /** Ends a ride of the user 40 minutes after it was due: an overtime fine of 1.50 EUR (BR-19); returns its id. */
    private String lateFine(AppUser user) throws Exception {
        String ride = api.rideOf(user);
        jdbc.update("UPDATE rides SET started_at = now() - interval '3 hours', due_at = now() - interval '40 minutes' "
            + "WHERE id = ?", ride);
        api.endRide(user, ride, api.terminal(10)).andExpect(status().isOk());
        return JsonPath.read(fines(user).andReturn().getResponse().getContentAsString(), "$[0].id");
    }

    private ResultActions fines(AppUser user) throws Exception {
        return mvc.perform(get("/api/fines").header("Authorization", api.bearer(user))).andExpect(status().isOk());
    }

    private ResultActions pay(String bearer, String fine) throws Exception {
        return mvc.perform(post("/api/fines/" + fine + "/payment").header("Authorization", bearer));
    }

    private List<String> paymentStatuses(String fine) {
        return jdbc.queryForList("SELECT status FROM payments WHERE fine_id = ? ORDER BY created_at", String.class,
            fine);
    }

    @Test
    @DisplayName("With a card registered, a new fine is charged at once for its amount and is PAID")
    void testChargedAutomatically() throws Exception {
        registerCard(rider, "tok_visa").andExpect(status().isNoContent());

        String fine = lateFine(rider);

        fines(rider).andExpect(jsonPath("$[0].status").value("PAID"))
            .andExpect(jsonPath("$[0].amount").value(1.50));
        assertThat(gateway.charges(PaymentAttempts.fineKey(fine, 0))).singleElement()
            .satisfies(charge -> assertThat(charge.amount()).isEqualByComparingTo("1.50"));
    }

    @Test
    @DisplayName("Without a card, the fine stays UNPAID and paying it is 409 until a card is registered")
    void testNoCard() throws Exception {
        String fine = lateFine(rider);

        fines(rider).andExpect(jsonPath("$[0].status").value("UNPAID"));
        pay(api.bearer(rider), fine)
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("no payment card registered"));

        registerCard(rider, "tok_visa").andExpect(status().isNoContent());
        pay(api.bearer(rider), fine).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));
        pay(api.bearer(rider), fine).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("fine is already paid"));
    }

    @Test
    @DisplayName("A declined charge leaves the fine UNPAID; paying with the same card is 409 \"payment declined\"")
    void testDeclined() throws Exception {
        registerCard(rider, "tok_declined").andExpect(status().isNoContent());
        String fine = lateFine(rider);

        fines(rider).andExpect(jsonPath("$[0].status").value("UNPAID"));
        pay(api.bearer(rider), fine).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("payment declined"));

        registerCard(rider, "tok_visa").andExpect(status().isNoContent());
        pay(api.bearer(rider), fine).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));
    }

    @Test
    @DisplayName("After the gateway did not answer, paying again asks for the status of the same key and is PAID")
    void testRetryAfterNoAnswer() throws Exception {
        registerCard(rider, "tok_timeout_once").andExpect(status().isNoContent());
        String fine = lateFine(rider);
        fines(rider).andExpect(jsonPath("$[0].status").value("UNPAID"));

        pay(api.bearer(rider), fine).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));

        String key = PaymentAttempts.fineKey(fine, 0);
        assertThat(gateway.charges(key)).hasSize(1);
        assertThat(gateway.statuses(key)).hasSize(1);
        assertThat(paymentStatuses(fine)).containsExactly("AUTHORISED");
    }

    @Test
    @DisplayName("After no answer, changing the card reconciles the attempt with the card it was sent with (BR-25)")
    void testReconcileUsesStoredPaymentMethod() throws Exception {
        registerCard(rider, "tok_timeout_once").andExpect(status().isNoContent());
        String fine = lateFine(rider);
        registerCard(rider, "tok_visa").andExpect(status().isNoContent());

        pay(api.bearer(rider), fine).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));

        String key = PaymentAttempts.fineKey(fine, 0);
        assertThat(gateway.charges(key)).hasSize(1);
        assertThat(gateway.statuses(key)).singleElement()
            .satisfies(call -> assertThat(call.cardToken()).isEqualTo("tok_timeout_once"));
        assertThat(jdbc.queryForObject("SELECT payment_method FROM payments WHERE idempotency_key = ?", String.class,
            key)).isEqualTo("tok_timeout_once");
    }

    @Test
    @DisplayName("A card the gateway refuses is a 400 Problem Details and is never stored")
    void testGatewayRefusesCard() throws Exception {
        registerCard(rider, "tok_invalid").andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("invalid payment method"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM payment_cards WHERE user_id = ?", Long.class,
            rider.getId())).isZero();
    }

    @Test
    @DisplayName("A gateway failure is 503, the attempt is kept, and the fine can be paid later")
    void testGatewayFailure() throws Exception {
        registerCard(rider, "tok_unavailable").andExpect(status().isNoContent());
        String fine = lateFine(rider);

        fines(rider).andExpect(jsonPath("$[0].status").value("UNPAID"));
        pay(api.bearer(rider), fine).andExpect(status().isServiceUnavailable())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("payment gateway unavailable, try again later"));
        assertThat(paymentStatuses(fine)).containsExactly("FAILED", "FAILED");

        registerCard(rider, "tok_visa").andExpect(status().isNoContent());
        pay(api.bearer(rider), fine).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));
    }

    @Test
    @DisplayName("A fine that was never sent to the gateway is charged by the reconciliation sweep")
    void testSweepChargesAnUnsentFine() throws Exception {
        String fine = lateFine(rider);
        fines(rider).andExpect(jsonPath("$[0].status").value("UNPAID"));
        registerCard(rider, "tok_visa").andExpect(status().isNoContent());

        payments.chargeOutstandingFines();

        fines(rider).andExpect(jsonPath("$[0].status").value("PAID"));
        assertThat(gateway.charges(PaymentAttempts.fineKey(fine, 0))).hasSize(1);
    }

    @Test
    @DisplayName("Paying another user's fine is 403, an unknown fine 404, and without a token 401")
    void testAccess() throws Exception {
        String fine = lateFine(rider);

        pay(api.bearer(api.endUser()), fine).andExpect(status().isForbidden());
        pay(api.bearer(rider), "no-such-fine").andExpect(status().isNotFound());
        mvc.perform(post("/api/fines/" + fine + "/payment")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/me/payment-card").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
        fines(rider).andExpect(jsonPath("$[0].status").value("UNPAID"));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Only end users pay fines and register cards: any other role is 403")
    @EnumSource(value = Role.class, names = "END_USER", mode = EnumSource.Mode.EXCLUDE)
    void testOtherRoles(Role role) throws Exception {
        AppUser staff = api.user(role);

        pay(api.bearer(staff), "any-fine").andExpect(status().isForbidden());
        registerCard(staff, "tok_visa").andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "[{0}]")
    @DisplayName("A card number, spaced or not, or anything that is not a gateway token, is 400 and never stored")
    @ValueSource(strings = {"4111111111111111", "4111 1111 1111 1111", "4111-1111-1111-1111", "", "_tok_visa"})
    void testInvalidCardToken(String token) throws Exception {
        registerCard(rider, token).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM payment_cards WHERE user_id = ?", Long.class,
            rider.getId())).isZero();
    }

    @Test
    @DisplayName("A charge that failed before the gateway took it is sent again by the sweep")
    void testSweepRetriesAFailedCharge() throws Exception {
        registerCard(rider, "tok_unavailable").andExpect(status().isNoContent());
        String fine = lateFine(rider);
        assertThat(paymentStatuses(fine)).containsOnly("FAILED");
        registerCard(rider, "tok_visa").andExpect(status().isNoContent());

        payments.chargeOutstandingFines();

        fines(rider).andExpect(jsonPath("$[0].status").value("PAID"));
    }

    @Test
    @DisplayName("A charge that got no answer is reconciled by the sweep under the same key, never charged twice")
    void testSweepReconcilesNoAnswer() throws Exception {
        registerCard(rider, "tok_timeout_once").andExpect(status().isNoContent());
        String fine = lateFine(rider);
        assertThat(paymentStatuses(fine)).containsExactly("NO_ANSWER");

        payments.chargeOutstandingFines();

        fines(rider).andExpect(jsonPath("$[0].status").value("PAID"));
        assertThat(gateway.charges(PaymentAttempts.fineKey(fine, 0))).hasSize(1);
        assertThat(paymentStatuses(fine)).containsExactly("AUTHORISED");
    }

    @Test
    @DisplayName("A declined charge is left for the user to pay: the sweep does not send it again")
    void testSweepLeavesADecline() throws Exception {
        registerCard(rider, "tok_declined").andExpect(status().isNoContent());
        String fine = lateFine(rider);

        payments.chargeOutstandingFines();

        fines(rider).andExpect(jsonPath("$[0].status").value("UNPAID"));
        assertThat(paymentStatuses(fine)).containsExactly("DECLINED");
    }

    @Test
    @DisplayName("Once the fine is paid, the user can reserve again (BR-23)")
    void testPaidFineUnblocks() throws Exception {
        String fine = lateFine(rider);
        String bike = api.availableBike();
        api.reserve(rider, bike, ApiFixture.inMinutes(10), ApiFixture.inMinutes(70))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("unpaid fines"));

        registerCard(rider, "tok_visa").andExpect(status().isNoContent());
        pay(api.bearer(rider), fine).andExpect(status().isOk());

        api.reserve(rider, bike, ApiFixture.inMinutes(10), ApiFixture.inMinutes(70)).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("The database keeps one attempt per idempotency key, so a key is never charged twice (BR-25)")
    void testIdempotencyKeyUnique() throws Exception {
        String fine = lateFine(rider);
        String key = ApiFixture.unique("key");
        String insert = "INSERT INTO payments (id, user_id, fine_id, amount, idempotency_key, status, created_at) "
            + "VALUES (?, ?, ?, 1.50, ?, 'DECLINED', now())";
        jdbc.update(insert, UUID.randomUUID().toString(), rider.getId(), fine, key);

        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID().toString(), rider.getId(), fine, key))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("The database keeps at most one authorised payment per fine")
    void testOneAuthorisedPaymentPerFine() throws Exception {
        String fine = lateFine(rider);
        String insert = "INSERT INTO payments (id, user_id, fine_id, amount, idempotency_key, status, created_at) "
            + "VALUES (?, ?, ?, 1.50, ?, 'AUTHORISED', now())";
        jdbc.update(insert, UUID.randomUUID().toString(), rider.getId(), fine, ApiFixture.unique("key"));

        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID().toString(), rider.getId(), fine,
            ApiFixture.unique("key"))).isInstanceOf(DataIntegrityViolationException.class);
    }
}
