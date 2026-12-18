package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pt.ua.tqs.omnicampus.integration.ApiFixture.inMinutes;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** Subscribing to rental plans (SCRUM-51) and paying them (SCRUM-52): BR-11 to BR-14 against PostgreSQL. */
class PlanIT extends AbstractOmniCampusIT {

    private static final String ACTIVE_PLAN = "user already has an active plan or waiting request";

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

    private ResultActions registerCard(AppUser user) throws Exception {
        return mvc.perform(put("/api/me/payment-card").header("Authorization", api.bearer(user))
            .contentType(MediaType.APPLICATION_JSON).content("{\"cardToken\":\"tok_visa\"}"));
    }

    /**
     * Subscribes the user and pays the plan (SCRUM-52, BR-14); returns the subscription JSON, whose plan is PENDING
     * in the response and ACTIVE in the database.
     */
    private String paidPlan(AppUser user, String planType, String bikeType) throws Exception {
        registerCard(user).andExpect(status().isNoContent());
        String json = api.subscribe(user, planType, bikeType)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.outcome").value("PENDING_PAYMENT"))
            .andExpect(jsonPath("$.plan.status").value("PENDING_PAYMENT"))
            .andReturn().getResponse().getContentAsString();
        String plan = JsonPath.read(json, "$.plan.id");
        mvc.perform(post("/api/plans/" + plan + "/payment").header("Authorization", api.bearer(user)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ACTIVE"));
        return json;
    }

    @Test
    @DisplayName("Anonymous requests to subscribe or list plans get 401")
    void testAnonymous() throws Exception {
        mvc.perform(post("/api/plans").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/plans")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Only end users subscribe to plans (BR-02)")
    @EnumSource(value = Role.class, names = "END_USER", mode = EnumSource.Mode.EXCLUDE)
    void testOtherRolesForbidden(Role role) throws Exception {
        api.subscribe(api.user(role), "MONTH", "E_BIKE").andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("A free plan bike is held for the new plan, which only its holder sees in their plans (BR-13)")
    void testSubscribe() throws Exception {
        AppUser holder = api.endUser();
        api.freePlanBike("E_BIKE");

        String json = paidPlan(holder, "SEMESTER", "E_BIKE");
        String bike = JsonPath.read(json, "$.plan.bikeId");

        assertThat(api.bikeState(bike)).isEqualTo("RESERVED");
        mvc.perform(get("/api/plans").header("Authorization", api.bearer(holder)))
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].bikeId").value(bike))
            .andExpect(jsonPath("$[0].planType").value("SEMESTER"))
            .andExpect(jsonPath("$[0].price").value(60.00))
            .andExpect(jsonPath("$[0].status").value("ACTIVE"));
        mvc.perform(get("/api/plans").header("Authorization", api.bearer(api.endUser())))
            .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("With no free plan bike of the type, the request waits in the waiting list")
    void testWaitingList() throws Exception {
        api.noFreePlanBike("ADAPTED_BIKE");

        api.subscribe(api.endUser(), "YEAR", "ADAPTED_BIKE")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.outcome").value("WAITING"))
            .andExpect(jsonPath("$.waitingRequest.status").value("WAITING"))
            .andExpect(jsonPath("$.waitingRequest.bikeType").value("ADAPTED_BIKE"))
            .andExpect(jsonPath("$.plan").doesNotExist());
    }

    @Test
    @DisplayName("A user with an active plan or a waiting request cannot ask for another plan (BR-12)")
    void testOnePlanOrRequestPerUser() throws Exception {
        AppUser holder = api.endUser();
        api.freePlanBike("E_BIKE");
        paidPlan(holder, "MONTH", "E_BIKE");
        api.subscribe(holder, "YEAR", "E_BIKE").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value(ACTIVE_PLAN));

        AppUser applicant = api.endUser();
        api.noFreePlanBike("ADAPTED_BIKE");
        api.subscribe(applicant, "MONTH", "ADAPTED_BIKE").andExpect(jsonPath("$.outcome").value("WAITING"));
        api.subscribe(applicant, "MONTH", "ADAPTED_BIKE").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value(ACTIVE_PLAN));
    }

    @Test
    @DisplayName("A plan awaiting payment already holds the bike and the user's place (BR-12, BR-14)")
    void testUnpaidPlanHoldsTheBike() throws Exception {
        AppUser holder = api.endUser();
        api.freePlanBike("E_BIKE");
        registerCard(holder).andExpect(status().isNoContent());

        api.subscribe(holder, "MONTH", "E_BIKE")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.outcome").value("PENDING_PAYMENT"))
            .andExpect(jsonPath("$.plan.depositStatus").doesNotExist());
        api.subscribe(holder, "YEAR", "E_BIKE").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value(ACTIVE_PLAN));
    }

    @Test
    @DisplayName("The holder rides the plan bike without a reservation and it is held again when docked; others cannot")
    void testPlanBikeHeldForItsHolder() throws Exception {
        AppUser holder = api.endUser();
        api.freePlanBike("E_BIKE");
        String bike = JsonPath.read(paidPlan(holder, "MONTH", "E_BIKE"), "$.plan.bikeId");
        jdbc.update("UPDATE bikes SET last_telemetry_at = now(), battery_pct = 90 WHERE id = ?", bike);

        AppUser other = api.endUser();
        api.reserve(other, bike, inMinutes(10), inMinutes(40)).andExpect(status().isConflict());
        api.startRide(other, bike).andExpect(status().isConflict());
        String ride = ApiFixture.id(api.startRide(holder, bike).andExpect(jsonPath("$.planId").isNotEmpty()));
        assertThat(api.bikeState(bike)).isEqualTo("IN_USE");

        api.endRide(holder, ride, api.terminal(5)).andExpect(status().isOk())
            .andExpect(jsonPath("$.overtimeMinutes").value(0));
        assertThat(api.bikeState(bike)).isEqualTo("RESERVED");
    }

    @Test
    @DisplayName("A plan past its end date cannot start a ride: 409, not a 500 (BR-13)")
    void testExpiredPlanCannotStartRide() throws Exception {
        AppUser holder = api.endUser();
        api.freePlanBike("E_BIKE");
        String paid = paidPlan(holder, "MONTH", "E_BIKE");
        String plan = JsonPath.read(paid, "$.plan.id");
        String bike = JsonPath.read(paid, "$.plan.bikeId");
        jdbc.update("UPDATE rental_plans SET start_date = current_date - 40, end_date = current_date - 10 "
            + "WHERE id = ?", plan);

        api.startRide(holder, bike)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("bike is no longer available"));
    }

    @Test
    @DisplayName("A plan bike with an open ticket cannot be ridden by its holder, and stays held for them (BR-26)")
    void testPlanBikeWithTicket() throws Exception {
        AppUser holder = api.endUser();
        api.freePlanBike("E_BIKE");
        String bike = JsonPath.read(paidPlan(holder, "MONTH", "E_BIKE"), "$.plan.bikeId");

        mvc.perform(post("/api/tickets").header("Authorization", api.operator()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"bikeId\":\"%s\",\"severity\":\"HIGH\",\"description\":\"brakes\"}".formatted(bike)))
            .andExpect(status().isCreated());

        api.startRide(holder, bike)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("bike has an open ticket"));
        assertThat(api.bikeState(bike)).isEqualTo("RESERVED");
    }

    @Test
    @DisplayName("Two users asking at once for the last free plan bike of a type: one gets it, the other waits")
    void testConcurrentSubscriptions() throws Exception {
        api.noFreePlanBike("CARGO_BIKE");
        api.freePlanBike("CARGO_BIKE");
        List<AppUser> applicants = List.of(api.endUser(), api.endUser());
        applicants.forEach(user -> {
            try {
                registerCard(user).andExpect(status().isNoContent());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<String>> outcomes = applicants.stream().map(user -> pool.submit(() -> {
                start.await();
                return JsonPath.<String>read(api.subscribe(user, "MONTH", "CARGO_BIKE").andReturn().getResponse()
                    .getContentAsString(), "$.outcome");
            })).toList();
            start.countDown();
            assertThat(List.of(outcomes.get(0).get(), outcomes.get(1).get()))
                .containsExactlyInAnyOrder("PENDING_PAYMENT", "WAITING");
        }
    }

    @Test
    @DisplayName("An unknown plan or bike type is a 400")
    void testInvalidInput() throws Exception {
        api.subscribe(api.endUser(), "WEEK", "E_BIKE").andExpect(status().isBadRequest());
        api.subscribe(api.endUser(), "MONTH", "SCOOTER").andExpect(status().isBadRequest());
    }
}
