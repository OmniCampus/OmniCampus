package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.UserGroup;
import pt.ua.tqs.omnicampus.plans.application.WaitingListSweeper;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** The waiting list ordered by priority (SCRUM-55): tier, then time of request (BR-16, BR-17). */
class WaitingListPriorityIT extends AbstractOmniCampusIT {

    private static final String TYPE = "CARGO_BIKE";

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

    private ApiFixture api;

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
        api.noFreePlanBike(TYPE);
        api.emptyWaitingList(TYPE);
    }

    /** An end user of this group, with this claim already verified by the client manager (BR-03). */
    private AppUser applicant(UserGroup group, String verifiedCriterion) {
        String email = ApiFixture.unique("applicant").toLowerCase() + "@uvs.example";
        AppUser user = users.save(new AppUser(UUID.randomUUID().toString(), email, "hash", "Applicant", Role.END_USER,
            group));
        if (verifiedCriterion != null) {
            jdbc.update("INSERT INTO priority_claims (id, user_id, criterion, status, declared_at, decided_at)"
                + " VALUES (?, ?, ?, 'VERIFIED', ?, ?)", UUID.randomUUID().toString(), user.getId(), verifiedCriterion,
                Timestamp.from(Instant.now()), Timestamp.from(Instant.now()));
        }
        return user;
    }

    private String request(AppUser applicant, String planType, String bikeType) throws Exception {
        return api.subscribe(applicant, planType, bikeType)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.outcome").value("WAITING"))
            .andReturn().getResponse().getContentAsString();
    }

    private String myRequest(AppUser applicant) throws Exception {
        return mvc.perform(get("/api/waiting-list-requests").header("Authorization", api.bearer(applicant)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
    }

    private static int intAt(String json, String path) {
        return ((Number) JsonPath.read(json, path)).intValue();
    }

    private String activatePlanBike(String type) throws Exception {
        String bike = api.bike(api.terminal(10), "PLAN", type);
        mvc.perform(patch("/api/bikes/" + bike + "/activate").header("Authorization", api.operator()))
            .andExpect(status().isOk());
        return bike;
    }

    @Test
    @DisplayName("Each request is stored with its applicant's tier, and the list is ordered by tier, then time")
    void testOrderedByTier() throws Exception {
        AppUser otherStudent = applicant(UserGroup.STUDENT, null);
        AppUser farStudent = applicant(UserGroup.STUDENT, "DISTANCE_OVER_3_KM");
        AppUser grantHolder = applicant(UserGroup.STUDENT, "SOCIAL_SUPPORT_GRANT");
        AppUser staff = applicant(UserGroup.STAFF, null);

        String third = request(otherStudent, "SEMESTER", TYPE);
        assertThat(intAt(third, "$.waitingRequest.priorityTier")).isEqualTo(3);
        assertThat(intAt(third, "$.waitingRequest.position")).isEqualTo(1);

        String second = request(farStudent, "MONTH", TYPE);
        assertThat(intAt(second, "$.waitingRequest.priorityTier")).isEqualTo(2);
        assertThat(intAt(second, "$.waitingRequest.position")).isEqualTo(1);

        String first = request(grantHolder, "YEAR", TYPE);
        assertThat(intAt(first, "$.waitingRequest.priorityTier")).isEqualTo(1);
        assertThat(intAt(first, "$.waitingRequest.position")).isEqualTo(1);

        String last = request(staff, "MONTH", TYPE);
        assertThat(intAt(last, "$.waitingRequest.priorityTier")).isEqualTo(4);
        assertThat(intAt(last, "$.waitingRequest.position")).isEqualTo(4);

        assertThat(intAt(myRequest(otherStudent), "$[0].position")).isEqualTo(3);
        assertThat(intAt(myRequest(farStudent), "$[0].position")).isEqualTo(2);
    }

    @Test
    @DisplayName("A freed plan bike is offered to the lower tier first, even if it asked later, and held for it")
    void testLowerTierServedFirst() throws Exception {
        AppUser tier3 = applicant(UserGroup.STUDENT, null);
        AppUser tier2 = applicant(UserGroup.STUDENT, "DISTANCE_OVER_3_KM");
        request(tier3, "MONTH", TYPE);
        request(tier2, "YEAR", TYPE);

        String bike = activatePlanBike(TYPE);

        String offered = myRequest(tier2);
        assertThat((String) JsonPath.read(offered, "$[0].status")).isEqualTo("OFFERED");
        assertThat((String) JsonPath.read(offered, "$[0].offeredBikeId")).isEqualTo(bike);
        assertThat(api.bikeState(bike)).isEqualTo("RESERVED");
        String waiting = myRequest(tier3);
        assertThat((String) JsonPath.read(waiting, "$[0].status")).isEqualTo("WAITING");
        assertThat(intAt(waiting, "$[0].position")).isEqualTo(1);
    }

    @Test
    @DisplayName("A bike of another type is not offered: the applicant keeps their place and no offer")
    void testOnlyTheRequestedType() throws Exception {
        api.noFreePlanBike("ADAPTED_BIKE");
        api.emptyWaitingList("ADAPTED_BIKE");
        AppUser applicant = applicant(UserGroup.STUDENT, null);
        request(applicant, "MONTH", "ADAPTED_BIKE");

        String bike = activatePlanBike(TYPE);

        String mine = myRequest(applicant);
        assertThat((String) JsonPath.read(mine, "$[0].status")).isEqualTo("WAITING");
        assertThat(intAt(mine, "$[0].position")).isEqualTo(1);
        assertThat(api.bikeState(bike)).isEqualTo("AVAILABLE");
    }

    /** A plan bike that became free without an announcement: an offer lost after a failure or a restart. */
    private String forgottenFreePlanBike() throws Exception {
        String bike = api.bike(api.terminal(10), "PLAN", TYPE);
        jdbc.update("UPDATE bikes SET state = 'AVAILABLE' WHERE id = ?", bike);
        return bike;
    }

    @Test
    @DisplayName("A newcomer of the same tier joins the list behind those waiting, and a free plan bike goes to the head")
    void testNewcomerDoesNotJumpTheQueue() throws Exception {
        AppUser waiting = applicant(UserGroup.STUDENT, null);
        request(waiting, "MONTH", TYPE);
        String bike = forgottenFreePlanBike();

        // Same tier: the earlier request is the head (BR-17); a higher tier would legitimately come first.
        String newcomer = request(applicant(UserGroup.STUDENT, null), "YEAR", TYPE);

        assertThat(intAt(newcomer, "$.waitingRequest.position")).isEqualTo(1);
        String head = myRequest(waiting);
        assertThat((String) JsonPath.read(head, "$[0].status")).isEqualTo("OFFERED");
        assertThat((String) JsonPath.read(head, "$[0].offeredBikeId")).isEqualTo(bike);
        assertThat(api.bikeState(bike)).isEqualTo("RESERVED");
    }

    @Test
    @DisplayName("The periodic sweep offers a free plan bike whose offer was lost to the head of the list")
    void testSweepRecoversALostOffer() throws Exception {
        AppUser waiting = applicant(UserGroup.STUDENT, "DISTANCE_OVER_3_KM");
        request(waiting, "SEMESTER", TYPE);
        String bike = forgottenFreePlanBike();

        sweeper.sweep();

        String head = myRequest(waiting);
        assertThat((String) JsonPath.read(head, "$[0].status")).isEqualTo("OFFERED");
        assertThat((String) JsonPath.read(head, "$[0].offeredBikeId")).isEqualTo(bike);
        assertThat(api.bikeState(bike)).isEqualTo("RESERVED");
    }
}
