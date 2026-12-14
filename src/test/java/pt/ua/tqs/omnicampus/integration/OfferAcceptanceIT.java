package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.UserGroup;
import pt.ua.tqs.omnicampus.plans.application.PlanPaymentExpiryJob;
import pt.ua.tqs.omnicampus.plans.application.PlanService;
import pt.ua.tqs.omnicampus.plans.application.WaitingListSweeper;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** Accepting, declining and the 48-hour validity of a waiting-list offer (SCRUM-56, BR-14, BR-18). */
@Import(TestClockConfig.class)
class OfferAcceptanceIT extends AbstractOmniCampusIT {

    private static final String TYPE = "ADAPTED_BIKE";
    /** The clock the tests fix, so that a deadline 48 hours away is exact and nothing sleeps. */
    private static final Instant NOW = Instant.parse("2026-12-07T09:00:00Z");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private WaitingListSweeper sweeper;

    @Autowired
    private PlanPaymentExpiryJob planExpiry;

    @Autowired
    private MutableClock clock;

    private ApiFixture api;

    /** The clock is shared by the test context; leaving it at NOW would freeze the other classes' timers. */
    @AfterEach
    void resetTheClock() {
        clock.reset();
    }

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
        api.noFreePlanBike(TYPE);
        api.emptyWaitingList(TYPE);
        endOpenOffers();
        clock.set(NOW);
    }

    /**
     * Ends the offers other tests of the run left for this type. The database is shared, and a sweep at a fixed time
     * would end them too and hand their released bikes to the applicant of the test.
     */
    private void endOpenOffers() {
        jdbc.update("UPDATE bikes SET state = 'MAINTENANCE' WHERE id IN (SELECT offered_bike_id"
            + " FROM waiting_list_requests WHERE bike_type = ? AND status = 'OFFERED')", TYPE);
        jdbc.update("UPDATE waiting_list_requests SET status = 'EXPIRED', offered_bike_id = NULL,"
            + " offer_expires_at = NULL WHERE bike_type = ? AND status = 'OFFERED'", TYPE);
    }

    /** An end user of this group, with this claim verified by the client manager (BR-03). */
    private AppUser applicant(UserGroup group, String verifiedCriterion) {
        String email = ApiFixture.unique("offer").toLowerCase() + "@uvs.example";
        AppUser user = users.save(new AppUser(UUID.randomUUID().toString(), email, "hash", "Applicant", Role.END_USER,
            group));
        if (verifiedCriterion != null) {
            jdbc.update("INSERT INTO priority_claims (id, user_id, criterion, status, declared_at, decided_at)"
                + " VALUES (?, ?, ?, 'VERIFIED', ?, ?)", UUID.randomUUID().toString(), user.getId(), verifiedCriterion,
                Timestamp.from(NOW), Timestamp.from(NOW));
        }
        return user;
    }

    /** A tier 2 applicant, and a staff applicant waiting behind for the same bike type. */
    private AppUser[] twoApplicants() throws Exception {
        AppUser first = applicant(UserGroup.STUDENT, "DISTANCE_OVER_3_KM");
        AppUser second = applicant(UserGroup.STAFF, null);
        askForPlan(first);
        askForPlan(second);
        return new AppUser[] {first, second};
    }

    private String askForPlan(AppUser user) throws Exception {
        return api.subscribe(user, "MONTH", TYPE)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.outcome").value("WAITING"))
            .andReturn().getResponse().getContentAsString();
    }

    /** A plan bike of the type, activated by the operator, which offers it to the head of the list (BR-17). */
    private String offerPlanBike() throws Exception {
        String bike = api.bike(api.terminal(10), "PLAN", TYPE);
        mvc.perform(patch("/api/bikes/" + bike + "/activate").header("Authorization", api.operator()))
            .andExpect(status().isOk());
        return bike;
    }

    private String myRequests(AppUser user) throws Exception {
        return mvc.perform(get("/api/waiting-list-requests").header("Authorization", api.bearer(user)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
    }

    private String offerIdOf(AppUser user) throws Exception {
        return JsonPath.read(myRequests(user), "$[0].id");
    }

    private static String at(String json, String path) {
        return JsonPath.read(json, path);
    }

    private void answer(AppUser user, String offerId, String answer, int expectedStatus) throws Exception {
        mvc.perform(post("/api/offers/" + offerId + "/" + answer).header("Authorization", api.bearer(user)))
            .andExpect(status().is(expectedStatus));
    }

    /** A card on file, so the accepted plan can be paid (SCRUM-52, BR-14). */
    private void registerCard(AppUser user) throws Exception {
        mvc.perform(put("/api/me/payment-card").header("Authorization", api.bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content("{\"cardToken\":\"tok_visa\"}"))
            .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("AC1: a plan bike freed for the head of the list is offered for 48 hours and held RESERVED")
    void testOfferIsValidFor48Hours() throws Exception {
        AppUser[] applicants = twoApplicants();

        String bike = offerPlanBike();

        String offer = myRequests(applicants[0]);
        assertThat(at(offer, "$[0].status")).isEqualTo("OFFERED");
        assertThat(at(offer, "$[0].offeredBikeId")).isEqualTo(bike);
        assertThat(Instant.parse(at(offer, "$[0].offerExpiresAt"))).isEqualTo(NOW.plus(Duration.ofHours(48)));
        assertThat(api.bikeState(bike)).isEqualTo("RESERVED");
        assertThat(at(myRequests(applicants[1]), "$[0].status")).isEqualTo("WAITING");
    }

    @Test
    @DisplayName("AC2: accepting a valid offer holds the plan of the offered bike for its payment")
    void testAcceptActivatesThePlan() throws Exception {
        AppUser[] applicants = twoApplicants();
        String bike = offerPlanBike();
        registerCard(applicants[0]);

        String plan = mvc.perform(post("/api/offers/" + offerIdOf(applicants[0]) + "/accept")
                .header("Authorization", api.bearer(applicants[0])))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
            .andExpect(jsonPath("$.bikeId").value(bike))
            .andExpect(jsonPath("$.planType").value(PlanType.MONTH.name()))
            .andReturn().getResponse().getContentAsString();

        assertThat(at(plan, "$.startDate")).isEqualTo("2026-12-07");
        mvc.perform(post("/api/plans/" + JsonPath.<String>read(plan, "$.id") + "/payment")
                .header("Authorization", api.bearer(applicants[0])))
            .andExpect(status().isOk());
        assertThat(at(mvc.perform(get("/api/plans").header("Authorization", api.bearer(applicants[0])))
            .andReturn().getResponse().getContentAsString(), "$[0].status")).isEqualTo("ACTIVE");
        assertThat(at(myRequests(applicants[0]), "$[0].status")).isEqualTo("ACTIVE");
        assertThat(api.bikeState(bike)).isEqualTo("RESERVED");
        verifyStillWaiting(applicants, bike);
    }

    /** The next applicant of the list keeps waiting while the head holds the plan. */
    private void verifyStillWaiting(AppUser[] applicants, String bike) throws Exception {
        String next = myRequests(applicants[1]);
        assertThat(at(next, "$[0].status")).isEqualTo("WAITING");
        assertThat((Object) JsonPath.read(next, "$[0].offeredBikeId")).isNull();
    }

    @Test
    @DisplayName("AC3: an offer not answered in 48 hours is EXPIRED when the list is processed, and the next gets it")
    void testOfferExpiresAfter48Hours() throws Exception {
        AppUser[] applicants = twoApplicants();
        String bike = offerPlanBike();

        clock.set(NOW.plus(Duration.ofHours(48)));
        sweeper.sweep();

        String expired = myRequests(applicants[0]);
        assertThat(at(expired, "$[0].status")).isEqualTo("EXPIRED");
        assertThat((Object) JsonPath.read(expired, "$[0].offeredBikeId")).isNull();
        String next = myRequests(applicants[1]);
        assertThat(at(next, "$[0].status")).isEqualTo("OFFERED");
        assertThat(at(next, "$[0].offeredBikeId")).isEqualTo(bike);
        assertThat(Instant.parse(at(next, "$[0].offerExpiresAt"))).isEqualTo(NOW.plus(Duration.ofHours(96)));
        assertThat(api.bikeState(bike)).isEqualTo("RESERVED");
    }

    @Test
    @DisplayName("An offer answered at 47h59m is still valid: the boundary is the 48th hour, not earlier")
    void testOfferStillValidAt47h59m() throws Exception {
        AppUser[] applicants = twoApplicants();
        offerPlanBike();

        clock.set(NOW.plus(Duration.ofHours(47)).plus(Duration.ofMinutes(59)));
        sweeper.sweep();
        assertThat(at(myRequests(applicants[0]), "$[0].status")).isEqualTo("OFFERED");

        registerCard(applicants[0]);
        answer(applicants[0], offerIdOf(applicants[0]), "accept", 200);
        assertThat(at(myRequests(applicants[0]), "$[0].status")).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("AC4: declining an offer releases the bike to the next applicant at once, without waiting for a sweep")
    void testDeclineGoesToTheNextApplicant() throws Exception {
        AppUser[] applicants = twoApplicants();
        String bike = offerPlanBike();

        answer(applicants[0], offerIdOf(applicants[0]), "decline", 204);

        assertThat(at(myRequests(applicants[0]), "$[0].status")).isEqualTo("WITHDRAWN");
        String next = myRequests(applicants[1]);
        assertThat(at(next, "$[0].status")).isEqualTo("OFFERED");
        assertThat(at(next, "$[0].offeredBikeId")).isEqualTo(bike);
        assertThat(api.bikeState(bike)).isEqualTo("RESERVED");
    }

    @Test
    @DisplayName("An offer answered after its 48 hours is refused and no plan is created")
    void testAnswerAfterExpiryIsRefused() throws Exception {
        AppUser[] applicants = twoApplicants();
        offerPlanBike();
        String offerId = offerIdOf(applicants[0]);

        clock.set(NOW.plus(Duration.ofHours(48)));
        answer(applicants[0], offerId, "accept", 409);

        assertThat(mvc.perform(get("/api/plans").header("Authorization", api.bearer(applicants[0])))
            .andReturn().getResponse().getContentAsString()).isEqualTo("[]");
    }

    @Test
    @DisplayName("An offer cannot be answered twice: the second answer is refused, not turned into a second plan")
    void testAnsweredTwice() throws Exception {
        AppUser[] applicants = twoApplicants();
        offerPlanBike();
        String offerId = offerIdOf(applicants[0]);
        registerCard(applicants[0]);
        answer(applicants[0], offerId, "accept", 200);
        String planId = JsonPath.read(mvc.perform(get("/api/plans").header("Authorization", api.bearer(applicants[0])))
            .andReturn().getResponse().getContentAsString(), "$[0].id");
        mvc.perform(post("/api/plans/" + planId + "/payment").header("Authorization", api.bearer(applicants[0])))
            .andExpect(status().isOk());

        answer(applicants[0], offerId, "accept", 409);

        assertThat(mvc.perform(get("/api/plans").header("Authorization", api.bearer(applicants[0])))
            .andReturn().getResponse().getContentAsString()).containsOnlyOnce("\"status\":\"ACTIVE\"");
    }

    @Test
    @DisplayName("An unpaid plan that expires hands its bike to the waiting list (BR-14, BR-17)")
    void testExpiredPlanBikeGoesToTheWaitingList() throws Exception {
        AppUser[] applicants = twoApplicants();
        String bike = offerPlanBike();
        registerCard(applicants[0]);
        answer(applicants[0], offerIdOf(applicants[0]), "accept", 200);

        clock.set(NOW.plus(Duration.ofHours(48)).plus(Duration.ofMinutes(1)));
        planExpiry.expireUnpaidPlans();

        String next = myRequests(applicants[1]);
        assertThat(at(next, "$[0].status")).isEqualTo("OFFERED");
        assertThat(at(next, "$[0].offeredBikeId")).isEqualTo(bike);
    }

    @Test
    @DisplayName("Another user's offer cannot be accepted or declined (BR-02)")
    void testAnotherUsersOffer() throws Exception {
        AppUser[] applicants = twoApplicants();
        offerPlanBike();
        String offerId = offerIdOf(applicants[0]);

        answer(applicants[1], offerId, "accept", 403);
        answer(applicants[1], offerId, "decline", 403);

        assertThat(at(myRequests(applicants[0]), "$[0].status")).isEqualTo("OFFERED");
    }

    @Test
    @DisplayName("Accepting an offer is for end users only: anonymous is 401, an operator is 403")
    void testAuthorization() throws Exception {
        AppUser[] applicants = twoApplicants();
        offerPlanBike();
        String offerId = offerIdOf(applicants[0]);

        mvc.perform(post("/api/offers/" + offerId + "/accept")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/offers/" + offerId + "/decline")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/offers/" + offerId + "/accept").header("Authorization", api.operator()))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/offers/" + offerId + "/decline").header("Authorization", api.operator()))
            .andExpect(status().isForbidden());
        assertThat(at(myRequests(applicants[0]), "$[0].status")).isEqualTo("OFFERED");
    }

    @Test
    @DisplayName("An offer that does not exist is 404, as a problem detail")
    void testUnknownOffer() throws Exception {
        AppUser applicant = applicant(UserGroup.STUDENT, null);

        mvc.perform(post("/api/offers/" + UUID.randomUUID() + "/accept").header("Authorization",
                api.bearer(applicant)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.detail").value(PlanService.OFFER_NOT_FOUND));
    }

    @Test
    @DisplayName("An applicant with an unpaid fine cannot turn an offer into a plan (BR-23)")
    void testUnpaidFinesBlockThePlan() throws Exception {
        AppUser[] applicants = twoApplicants();
        offerPlanBike();
        String offerId = offerIdOf(applicants[0]);
        jdbc.update("INSERT INTO fines (id, user_id, type, amount, reason, status, created_at)"
            + " VALUES (?, ?, 'OVERTIME', 1.00, 'overtime', 'UNPAID', ?)", UUID.randomUUID().toString(),
            applicants[0].getId(), Timestamp.from(NOW));

        mvc.perform(post("/api/offers/" + offerId + "/accept").header("Authorization", api.bearer(applicants[0])))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("unpaid fines"));

        assertThat(at(myRequests(applicants[0]), "$[0].status")).isEqualTo("OFFERED");
    }

    private void withdraw(AppUser user, String requestId, int expectedStatus) throws Exception {
        mvc.perform(post("/api/waiting-list-requests/" + requestId + "/withdraw")
                .header("Authorization", api.bearer(user)))
            .andExpect(status().is(expectedStatus));
    }

    private static int positionIn(String requests) {
        return JsonPath.<Integer>read(requests, "$[0].position");
    }

    @Test
    @DisplayName("SCRUM-86: leaving while WAITING moves those behind up one place, and nobody ahead")
    void testWithdrawWhileWaiting() throws Exception {
        AppUser[] applicants = twoApplicants();
        AppUser last = applicant(UserGroup.STAFF, null);
        // A minute later than the other staff applicant: a tie of the same instant would be broken by a random id.
        clock.set(NOW.plus(Duration.ofMinutes(1)));
        askForPlan(last);
        assertThat(positionIn(myRequests(last))).isEqualTo(3);

        withdraw(applicants[1], offerIdOf(applicants[1]), 204);

        String left = myRequests(applicants[1]);
        assertThat(at(left, "$[0].status")).isEqualTo("WITHDRAWN");
        assertThat((Object) JsonPath.read(left, "$[0].position")).isNull();
        assertThat(positionIn(myRequests(applicants[0]))).isEqualTo(1);
        assertThat(positionIn(myRequests(last))).isEqualTo(2);
    }

    @Test
    @DisplayName("SCRUM-86: leaving with an open offer releases the bike to the next applicant at once")
    void testWithdrawWhileOffered() throws Exception {
        AppUser[] applicants = twoApplicants();
        String bike = offerPlanBike();

        withdraw(applicants[0], offerIdOf(applicants[0]), 204);

        String left = myRequests(applicants[0]);
        assertThat(at(left, "$[0].status")).isEqualTo("WITHDRAWN");
        assertThat((Object) JsonPath.read(left, "$[0].offeredBikeId")).isNull();
        String next = myRequests(applicants[1]);
        assertThat(at(next, "$[0].status")).isEqualTo("OFFERED");
        assertThat(at(next, "$[0].offeredBikeId")).isEqualTo(bike);
        assertThat(api.bikeState(bike)).isEqualTo("RESERVED");
    }

    @Test
    @DisplayName("SCRUM-86: who left can join again, at the end of their tier; leaving twice is refused")
    void testWithdrawTwiceAndJoinAgain() throws Exception {
        AppUser[] applicants = twoApplicants();
        String requestId = offerIdOf(applicants[0]);
        withdraw(applicants[0], requestId, 204);

        withdraw(applicants[0], requestId, 409);
        clock.set(NOW.plus(Duration.ofMinutes(1)));
        askForPlan(applicants[0]);

        assertThat(at(myRequests(applicants[0]), "$[0].status")).isEqualTo("WAITING");
    }

    @Test
    @DisplayName("SCRUM-86: only the applicant leaves: 401 anonymous, 403 another user or an operator, 404 unknown")
    void testWithdrawAuthorization() throws Exception {
        AppUser[] applicants = twoApplicants();
        String requestId = offerIdOf(applicants[0]);

        mvc.perform(post("/api/waiting-list-requests/" + requestId + "/withdraw"))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/waiting-list-requests/" + requestId + "/withdraw")
                .header("Authorization", api.operator()))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/waiting-list-requests/" + requestId + "/withdraw")
                .header("Authorization", api.bearer(applicants[1])))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.detail").value("cannot access another user's waiting-list requests"));
        withdraw(applicants[0], "unknown", 404);

        assertThat(at(myRequests(applicants[0]), "$[0].status")).isEqualTo("WAITING");
    }
}
