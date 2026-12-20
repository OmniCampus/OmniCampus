package pt.ua.tqs.omnicampus.integration;

import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.lessThan;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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

/** The end user's dashboard (SCRUM-68) through the API, against PostgreSQL: only the caller's own data. */
class ActivityIT extends AbstractOmniCampusIT {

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
    }

    /** A plan held and paid, so it is ACTIVE on the dashboard (SCRUM-52, BR-14). */
    private void activePlan(AppUser user) throws Exception {
        mvc.perform(put("/api/me/payment-card").header("Authorization", api.bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content("{\"cardToken\":\"tok_visa\"}"))
            .andExpect(status().isNoContent());
        String body = api.subscribe(user, "MONTH", "E_BIKE").andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        String plan = JsonPath.read(body, "$.plan.id");
        mvc.perform(post("/api/plans/" + plan + "/payment").header("Authorization", api.bearer(user)))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("A new end user has an empty dashboard")
    void testEmpty() throws Exception {
        mvc.perform(get("/api/me/activity").header("Authorization", api.bearer(api.endUser())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.current").isEmpty())
            .andExpect(jsonPath("$.plan").isEmpty())
            .andExpect(jsonPath("$.waitingRequest").isEmpty())
            .andExpect(jsonPath("$.pastRides.length()").value(0))
            .andExpect(jsonPath("$.money.length()").value(0));
    }

    @Test
    @DisplayName("A ride in progress is the current use, with its bike and the minutes left")
    void testRideInProgress() throws Exception {
        AppUser rider = api.endUser();
        String bike = api.availableBike();
        api.startRide(rider, bike).andExpect(status().isCreated());

        mvc.perform(get("/api/me/activity").header("Authorization", api.bearer(rider)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.current.kind").value("RIDE"))
            .andExpect(jsonPath("$.current.bikeId").value(bike))
            .andExpect(jsonPath("$.current.frameNumber").value(api.frameOf(bike)))
            .andExpect(jsonPath("$.current.minutesLeft").isNumber())
            .andExpect(jsonPath("$.current.started").value(true))
            .andExpect(jsonPath("$.current.startsInMillis").value(0));
    }

    @Test
    @DisplayName("Another user's ride in progress never shows on my dashboard (BR-02)")
    void testOtherUsersRideExcluded() throws Exception {
        AppUser me = api.endUser();
        AppUser other = api.endUser();
        api.startRide(other, api.availableBike()).andExpect(status().isCreated());

        mvc.perform(get("/api/me/activity").header("Authorization", api.bearer(me)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.current").isEmpty());
    }

    @Test
    @DisplayName("A ride past its due time shows a negative countdown, not zero")
    void testOverdueRide() throws Exception {
        AppUser rider = api.endUser();
        String ride = api.rideOf(rider);
        jdbc.update("UPDATE rides SET started_at = now() - interval '2 hours', due_at = now() - interval '10 minutes' "
            + "WHERE id = ?", ride);

        mvc.perform(get("/api/me/activity").header("Authorization", api.bearer(rider)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.current.kind").value("RIDE"))
            .andExpect(jsonPath("$.current.minutesLeft").value(lessThan(0)));
    }

    @Test
    @DisplayName("The active plan shows its end date")
    void testPlanEndDate() throws Exception {
        AppUser rider = api.endUser();
        api.freePlanBike("E_BIKE");
        activePlan(rider);

        mvc.perform(get("/api/me/activity").header("Authorization", api.bearer(rider)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.plan.status").value("ACTIVE"))
            .andExpect(jsonPath("$.plan.endDate").isNotEmpty());
    }

    @Test
    @DisplayName("The payment of a plan and the refund of its deposit are listed, the latest first (US-28)")
    void testPlanPaymentAndRefund() throws Exception {
        AppUser rider = api.endUser();
        api.freePlanBike("E_BIKE");
        activePlan(rider);
        String plans = mvc.perform(get("/api/plans").header("Authorization", api.bearer(rider)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        mvc.perform(post("/api/plans/" + JsonPath.read(plans, "$[0].id") + "/close")
            .header("Authorization", api.bearer(rider))).andExpect(status().isOk());
        // The deposit goes back once the operator inspected the returned bike (SCRUM-60).
        mvc.perform(post("/api/bikes/" + JsonPath.read(plans, "$[0].bikeId") + "/inspection")
                .header("Authorization", api.operator()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"damage\":[]}"))
            .andExpect(status().isOk());

        mvc.perform(get("/api/me/activity").header("Authorization", api.bearer(rider)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.money.length()").value(2))
            .andExpect(jsonPath("$.money[0].kind").value("REFUND"))
            .andExpect(jsonPath("$.money[0].amount").value(50.00))
            .andExpect(jsonPath("$.money[0].reason").value("deposit of the month plan"))
            .andExpect(jsonPath("$.money[0].status").value("AUTHORISED"))
            .andExpect(jsonPath("$.money[1].kind").value("PAYMENT"))
            .andExpect(jsonPath("$.money[1].amount").value(65.00))
            .andExpect(jsonPath("$.money[1].payable").value(false));
    }

    @Test
    @DisplayName("Another user's payments never show on my dashboard (BR-02)")
    void testOtherUsersPaymentsExcluded() throws Exception {
        api.freePlanBike("E_BIKE");
        activePlan(api.endUser());

        mvc.perform(get("/api/me/activity").header("Authorization", api.bearer(api.endUser())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.money.length()").value(0));
    }

    @Test
    @DisplayName("A waiting request shows its position in the list")
    void testWaitingRequestWithoutOffer() throws Exception {
        AppUser rider = api.endUser();
        api.noFreePlanBike("E_BIKE");
        api.subscribe(rider, "MONTH", "E_BIKE").andExpect(status().isCreated());

        mvc.perform(get("/api/me/activity").header("Authorization", api.bearer(rider)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.waitingRequest.position").value(1));
    }

    @Test
    @DisplayName("I see the offer of an offered waiting request, with its bike and deadline")
    void testOfferedWaitingRequest() throws Exception {
        AppUser rider = api.endUser();
        api.noFreePlanBike("E_BIKE");
        api.subscribe(rider, "MONTH", "E_BIKE").andExpect(status().isCreated());
        String request = JsonPath.read(mvc.perform(get("/api/waiting-list-requests")
                .header("Authorization", api.bearer(rider)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$[0].id");
        String bike = api.bike(api.terminal(10), "PLAN", "E_BIKE");
        jdbc.update("UPDATE waiting_list_requests SET status = 'OFFERED', offered_bike_id = ?, "
            + "offer_expires_at = now() + interval '48 hours' WHERE id = ?", bike, request);

        mvc.perform(get("/api/me/activity").header("Authorization", api.bearer(rider)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.waitingRequest.id").value(request))
            .andExpect(jsonPath("$.waitingRequest.status").value("OFFERED"))
            .andExpect(jsonPath("$.waitingRequest.offeredBikeId").value(bike))
            .andExpect(jsonPath("$.waitingRequest.offerExpiresAt").isNotEmpty());
    }

    @Test
    @DisplayName("Another user's plan and reservation never show on my dashboard (BR-02)")
    void testOtherUsersPlanAndReservationExcluded() throws Exception {
        AppUser planner = api.endUser();
        api.freePlanBike("E_BIKE");
        activePlan(planner);
        AppUser reserver = api.endUser();
        api.reserve(reserver, api.availableBike(), ApiFixture.inMinutes(10), ApiFixture.inMinutes(70))
            .andExpect(status().isCreated());

        mvc.perform(get("/api/me/activity").header("Authorization", api.bearer(planner)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.plan.status").value("ACTIVE"))
            .andExpect(jsonPath("$.current").isEmpty());
        mvc.perform(get("/api/me/activity").header("Authorization", api.bearer(reserver)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.current.kind").value("RESERVATION"))
            .andExpect(jsonPath("$.current.started").value(false))
            .andExpect(jsonPath("$.current.startsInMillis").value(greaterThan(0)))
            .andExpect(jsonPath("$.plan").isEmpty());
    }

    @Test
    @DisplayName("Without a token the dashboard is 401")
    void testAnonymous() throws Exception {
        mvc.perform(get("/api/me/activity")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("The dashboard is the end user's own: any other role is 403")
    @EnumSource(value = Role.class, names = "END_USER", mode = EnumSource.Mode.EXCLUDE)
    void testOtherRoles(Role role) throws Exception {
        mvc.perform(get("/api/me/activity").header("Authorization", api.bearer(api.user(role))))
            .andExpect(status().isForbidden());
    }
}
