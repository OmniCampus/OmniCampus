package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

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
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** SCRUM-60, BR-22: the operator inspects returned bikes through the API, against PostgreSQL and the gateway. */
@Import(RecordingGatewayConfig.class)
class InspectionIT extends AbstractOmniCampusIT {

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

    private ResultActions inspect(String bike, String damage, String token) throws Exception {
        return mvc.perform(post("/api/bikes/" + bike + "/inspection").header("Authorization", token)
            .contentType(MediaType.APPLICATION_JSON).content("{\"damage\":[" + damage + "]}"));
    }

    private ResultActions inspect(String bike, String damage) throws Exception {
        return inspect(bike, damage, api.operator());
    }

    private void card(AppUser user, String token) throws Exception {
        mvc.perform(put("/api/me/payment-card").header("Authorization", api.bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content("{\"cardToken\":\"%s\"}".formatted(token)))
            .andExpect(status().isNoContent());
    }

    /** A paid SEMESTER plan of a free e-bike, closed by its holder with the bike docked; returns the plan id. */
    private String closedPlan(AppUser holder) throws Exception {
        card(holder, "tok_visa");
        api.freePlanBike("E_BIKE");
        String plan = JsonPath.read(api.subscribe(holder, "SEMESTER", "E_BIKE").andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(), "$.plan.id");
        mvc.perform(post("/api/plans/" + plan + "/payment").header("Authorization", api.bearer(holder)))
            .andExpect(status().isOk());
        mvc.perform(post("/api/plans/" + plan + "/close").header("Authorization", api.bearer(holder)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.depositStatus").value("HELD"));
        return plan;
    }

    private String bikeOf(String plan) {
        return jdbc.queryForObject("SELECT bike_id FROM rental_plans WHERE id = ?", String.class, plan);
    }

    @Test
    @DisplayName("A plan's damage is fined to its holder from the deposit, and the rest of the deposit is refunded")
    void testPlanDamage() throws Exception {
        AppUser holder = api.endUser();
        String plan = closedPlan(holder);

        inspect(bikeOf(plan), "\"brakes\"").andExpect(status().isOk())
            .andExpect(jsonPath("$.userId").value(holder.getId())).andExpect(jsonPath("$.planId").value(plan))
            .andExpect(jsonPath("$.fines.length()").value(1)).andExpect(jsonPath("$.fines[0].amount").value(25.00))
            .andExpect(jsonPath("$.fines[0].status").value("PAID")).andExpect(jsonPath("$.depositRefund").value(25.00))
            .andExpect(jsonPath("$.depositStatus").value("REFUNDED"));

        assertThat(gateway.refunds("refund-plan-" + plan + "-0")).singleElement()
            .satisfies(refund -> assertThat(refund.amount()).isEqualByComparingTo("25.00"));
    }

    @Test
    @DisplayName("Accepting the contest of a deposit damage fine refunds it from the plan's charge (BR-22, BR-24)")
    void testContestOfDepositDamageRefundsFromPlanCharge() throws Exception {
        AppUser holder = api.endUser();
        AppUser manager = api.user(Role.CLIENT_MANAGER);
        String plan = closedPlan(holder);
        String planCharge = jdbc.queryForObject("SELECT id FROM payments WHERE plan_id = ? AND kind = 'CHARGE' "
            + "ORDER BY created_at DESC LIMIT 1", String.class, plan);
        jdbc.update("UPDATE payments SET gateway_reference = 'pi_plan' WHERE id = ?", planCharge);
        inspect(bikeOf(plan), "\"BRAKES\"").andExpect(status().isOk())
            .andExpect(jsonPath("$.fines[0].amount").value(25.00)).andExpect(jsonPath("$.fines[0].status").value("PAID"));
        String fine = jdbc.queryForObject("SELECT id FROM fines WHERE plan_id = ? AND type = 'DAMAGE' "
            + "AND status = 'PAID'", String.class, plan);

        mvc.perform(post("/api/fines/" + fine + "/contest").header("Authorization", api.bearer(holder))
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"it was already damaged\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));
        mvc.perform(post("/api/fines/" + fine + "/contest/decision").header("Authorization", api.bearer(manager))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"accepted\":true,\"reply\":\"approved\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REFUNDED"));

        assertThat(gateway.refunds(PaymentAttempts.fineRefundKey(fine, 0))).singleElement().satisfies(refund -> {
            assertThat(refund.amount()).isEqualByComparingTo("25.00");
            assertThat(refund.chargeReference()).isEqualTo("pi_plan");
        });
    }

    @Test
    @DisplayName("Several items add up: the deposit pays the first ones and the rest is one unpaid fine")
    void testSeveralItems() throws Exception {
        AppUser holder = api.endUser();
        String plan = closedPlan(holder);

        inspect(bikeOf(plan), "\"BRAKES\",\"WHEEL\"").andExpect(status().isOk())
            .andExpect(jsonPath("$.fines.length()").value(3)).andExpect(jsonPath("$.depositStatus").value("FORFEITED"));

        assertThat(jdbc.queryForObject("SELECT sum(amount) FROM fines WHERE plan_id = ? AND type = 'DAMAGE' "
            + "AND status = 'PAID'", BigDecimal.class, plan)).isEqualByComparingTo("50.00");
        assertThat(jdbc.queryForObject("SELECT sum(amount) FROM fines WHERE plan_id = ? AND type = 'DAMAGE' "
            + "AND status = 'UNPAID'", BigDecimal.class, plan)).isEqualByComparingTo("15.00");
        assertThat(gateway.refunds("refund-plan-" + plan + "-0")).isEmpty();
    }

    @Test
    @DisplayName("A declined refund keeps the deposit held; inspecting again refunds it without fining twice")
    void testDeclinedRefundRetried() throws Exception {
        AppUser holder = api.endUser();
        String plan = closedPlan(holder);
        card(holder, "tok_declined");

        inspect(bikeOf(plan), "\"BRAKES\"").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("deposit refund declined"));
        card(holder, "tok_visa");
        inspect(bikeOf(plan), "\"WHEEL\"").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("the return was already inspected"));
        inspect(bikeOf(plan), "").andExpect(status().isOk())
            .andExpect(jsonPath("$.depositStatus").value("REFUNDED")).andExpect(jsonPath("$.fines.length()").value(1));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM fines WHERE plan_id = ? AND type = 'DAMAGE'", Long.class,
            plan)).isEqualTo(1L);
        inspect(bikeOf(plan), "").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("the bike has no return to inspect"));
    }

    @Test
    @DisplayName("A short-use bike's damage is charged in full to the rider of its last ride")
    void testRideDamage() throws Exception {
        AppUser rider = api.endUser();
        String terminal = api.terminal(4);
        String bike = api.availableBike(terminal);
        String ride = ApiFixture.id(api.startRide(rider, bike));
        api.endRide(rider, ride, terminal).andExpect(status().isOk());

        inspect(bike, "\"WHEEL\"").andExpect(status().isOk()).andExpect(jsonPath("$.rideId").value(ride))
            .andExpect(jsonPath("$.userId").value(rider.getId())).andExpect(jsonPath("$.fines[0].amount").value(40.00))
            .andExpect(jsonPath("$.fines[0].status").value("UNPAID")).andExpect(jsonPath("$.fines[0].payable").value(true))
            .andExpect(jsonPath("$.depositStatus").isEmpty());
    }

    /** A short-use bike ridden and docked by a new rider. */
    private String riddenBike() throws Exception {
        AppUser rider = api.endUser();
        String terminal = api.terminal(4);
        String bike = api.availableBike(terminal);
        api.endRide(rider, ApiFixture.id(api.startRide(rider, bike)), terminal).andExpect(status().isOk());
        return bike;
    }

    private long damageFinesOf(String bike) {
        return jdbc.queryForObject("SELECT count(*) FROM fines f JOIN rides r ON r.id = f.ride_id WHERE r.bike_id = ? "
            + "AND f.type = 'DAMAGE'", Long.class, bike);
    }

    @Test
    @DisplayName("A second inspection of the same ride is refused and fines nobody again")
    void testRideInspectedOnce() throws Exception {
        String bike = riddenBike();
        inspect(bike, "\"WHEEL\",\"BRAKES\"").andExpect(status().isOk());

        inspect(bike, "\"WHEEL\",\"BRAKES\"").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("the return was already inspected"));

        assertThat(damageFinesOf(bike)).isEqualTo(2);
    }

    @Test
    @DisplayName("Two operators inspecting the same ride at once: one records the damage, the others get 409")
    void testConcurrentRideInspections() throws Exception {
        String bike = riddenBike();
        String token = api.operator();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        List<Integer> statuses = new ArrayList<>();
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return inspect(bike, "\"WHEEL\"", token).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(statuses).containsOnly(200, 409).containsOnlyOnce(200);
        assertThat(damageFinesOf(bike)).isEqualTo(1);
    }

    @Test
    @DisplayName("A plan bike docked during its plan has no return to inspect: its ride is never fined")
    void testPlanBikeNeverFinedThroughTheRide() throws Exception {
        AppUser holder = api.endUser();
        card(holder, "tok_visa");
        String bike = api.freePlanBike("E_BIKE");
        // Only this bike is free, so the plan holds it.
        jdbc.update("UPDATE bikes SET state = 'MAINTENANCE' WHERE bike_usage = 'PLAN' AND type = 'E_BIKE' "
            + "AND state = 'AVAILABLE' AND id <> ?", bike);
        String plan = JsonPath.read(api.subscribe(holder, "SEMESTER", "E_BIKE").andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(), "$.plan.id");
        assertThat(bikeOf(plan)).isEqualTo(bike);
        mvc.perform(post("/api/plans/" + plan + "/payment").header("Authorization", api.bearer(holder)))
            .andExpect(status().isOk());
        String ride = ApiFixture.id(api.startRide(holder, bike).andExpect(status().isCreated()));
        api.endRide(holder, ride, api.terminal(4)).andExpect(status().isOk());

        inspect(bike, "\"WHEEL\"").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("the bike has no return to inspect"));

        assertThat(damageFinesOf(bike)).isZero();
    }

    @Test
    @DisplayName("A returned plan bike is not activated before its inspection, so its deposit is never left behind")
    void testActivateAfterTheInspection() throws Exception {
        String bike = bikeOf(closedPlan(api.endUser()));

        mvc.perform(patch("/api/bikes/" + bike + "/activate").header("Authorization", api.operator()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("the returned bike was not inspected yet"));
        inspect(bike, "").andExpect(status().isOk());

        mvc.perform(patch("/api/bikes/" + bike + "/activate").header("Authorization", api.operator()))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Unknown items, bikes never ridden, bikes in use and unknown bikes are refused, and nobody is fined")
    void testRefusals() throws Exception {
        String terminal = api.terminal(4);
        String idle = api.bike(terminal, "SHORT");
        String ridden = api.availableBike(terminal);
        AppUser rider = api.endUser();
        api.startRide(rider, ridden).andExpect(status().isCreated());

        inspect(idle, "\"SEAT\"").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("unknown damage item: SEAT"));
        inspect(idle, "").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("the bike has no return to inspect"));
        inspect(ridden, "").andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("bike was not returned"));
        inspect("no-such-bike", "").andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fines WHERE user_id = ?", Long.class, rider.getId()))
            .isZero();
    }

    @Test
    @DisplayName("A damage fine must name a ride or a plan in the database")
    void testDamageLinkConstraint() {
        AppUser user = api.endUser();

        assertThatThrownBy(() -> jdbc.update("INSERT INTO fines (id, user_id, type, amount, reason, status, created_at) "
            + "VALUES (?, ?, 'DAMAGE', 10.00, 'damage: LIGHTS', 'UNPAID', now())", UUID.randomUUID().toString(),
            user.getId())).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Inspecting without a token is 401")
    void testAnonymous() throws Exception {
        mvc.perform(post("/api/bikes/b-1/inspection").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("End users, technicians and client managers cannot inspect bikes")
    @EnumSource(value = Role.class, names = {"END_USER", "TECHNICIAN", "CLIENT_MANAGER"})
    void testForbidden(Role role) throws Exception {
        inspect("b-1", "", api.bearer(api.user(role))).andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Operators and admins inspect bikes")
    @EnumSource(value = Role.class, names = {"OPERATOR", "ADMIN"})
    void testAllowed(Role role) throws Exception {
        String bike = api.bike(api.terminal(4), "SHORT");

        inspect(bike, "", api.bearer(api.user(role))).andExpect(status().isConflict());
    }

    @Test
    @DisplayName("The operator reads the price list, and every item of it can be recorded at an inspection")
    void testDamagePrices() throws Exception {
        String prices = mvc.perform(get("/api/bikes/damage-prices").header("Authorization", api.operator()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.item == 'BRAKES')].price").value(25.00))
            .andReturn().getResponse().getContentAsString();
        List<String> items = JsonPath.read(prices, "$[*].item");
        assertThat(items).isSorted().contains("LIGHTS", "FRAME");

        AppUser holder = api.endUser();
        inspect(bikeOf(closedPlan(holder)), items.stream().map("\"%s\""::formatted).collect(Collectors.joining(",")))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Only operators and admins read the price list: anonymous is 401, an end user 403")
    void testDamagePricesAccess() throws Exception {
        mvc.perform(get("/api/bikes/damage-prices")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/bikes/damage-prices").header("Authorization", api.bearer(api.endUser())))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/bikes/damage-prices").header("Authorization", api.bearer(api.user(Role.ADMIN))))
            .andExpect(status().isOk());
    }
}
