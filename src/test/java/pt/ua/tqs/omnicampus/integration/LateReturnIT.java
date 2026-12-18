package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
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

import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.payments.application.PaymentService;
import pt.ua.tqs.omnicampus.plans.application.LateReturnJob;
import pt.ua.tqs.omnicampus.plans.application.PlanRules;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;
import pt.ua.tqs.omnicampus.plans.infrastructure.RentalPlanRepository;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** The late-return fine of a plan (SCRUM-58, BR-20): the daily job, the operator view and the deposit. */
@Import(TestClockConfig.class)
class LateReturnIT extends AbstractOmniCampusIT {

    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");
    private static final String LATE_RETURNS = "/api/operator/late-returns";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private MutableClock clock;

    @Autowired
    private PlanRules planRules;

    @Autowired
    private PolicyService policy;

    @Autowired
    private LateReturnJob lateReturnJob;

    @Autowired
    private RentalPlanRepository plans;

    @Autowired
    private TerminalRepository terminals;

    @Autowired
    private BikeRepository bikes;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PaymentService payments;

    private ApiFixture api;

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
    }

    @AfterEach
    void resetTheClock() {
        clock.reset();
    }

    /** A plan of a fresh plan bike whose last day is {@code endDate}, and its holder. */
    private PlanOf planEndingOn(LocalDate endDate) {
        clock.set(endDate.minusDays(planRules.monthDays() - 1L).atStartOfDay(CAMPUS).toInstant());
        Terminal terminal = terminals.saveAndFlush(new Terminal(UUID.randomUUID().toString(), ApiFixture.unique("LR"), 5,
            40.63, -8.65));
        Bike bike = bikes.saveAndFlush(Bike.register(UUID.randomUUID().toString(), ApiFixture.unique("LR"), BikeType.E_BIKE,
            BikeUsage.PLAN, terminal));
        AppUser holder = api.endUser();
        RentalPlan plan = RentalPlan.subscribe(UUID.randomUUID().toString(), holder.getId(),
            bike.getId(), PlanType.MONTH, LocalDate.ofInstant(clock.instant(), CAMPUS), planRules.calendar(),
            planRules.priceOf(PlanType.MONTH), policy.deposit(), planRules.paymentValidity(), clock.instant());
        plan.activate();
        plans.saveAndFlush(plan);
        assertThat(plan.getEndDate()).isEqualTo(endDate);
        return new PlanOf(plan, holder);
    }

    /** The instant the plan's bike is due back: the start of the day after its last day. */
    private static Instant dueAt(RentalPlan plan) {
        return plan.getEndDate().plusDays(1).atStartOfDay(CAMPUS).toInstant();
    }

    private String lateReturnsAs(Role role) throws Exception {
        return mvc.perform(get(LATE_RETURNS).header("Authorization", api.bearer("lr-" + role.name().toLowerCase()
                + "@uvs.example", role)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
    }

    /** The operator's entry for this plan, from a fresh read of the late returns. */
    private Map<String, Object> entryOf(String planId) throws Exception {
        List<Map<String, Object>> rows = JsonPath.read(lateReturnsAs(Role.OPERATOR),
            "$[?(@.planId == '" + planId + "')]");
        assertThat(rows).as("late returns of plan %s", planId).hasSize(1);
        return rows.getFirst();
    }

    private List<Map<String, Object>> finesOf(AppUser holder) throws Exception {
        String json = mvc.perform(get("/api/fines").header("Authorization", api.bearer(holder)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$[*]");
    }

    @Test
    @DisplayName("Anonymous requests for the late returns get 401")
    void testAnonymous() throws Exception {
        mvc.perform(get(LATE_RETURNS)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("End users and client managers cannot see the plans still out (BR-02)")
    @EnumSource(value = Role.class, names = {"END_USER", "CLIENT_MANAGER"})
    void testForbiddenRoles(Role role) throws Exception {
        mvc.perform(get(LATE_RETURNS).header("Authorization", api.bearer("lr-" + role.name().toLowerCase()
                + "@uvs.example", role)))
            .andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Operators, technicians and admins see a plan past its end day")
    @EnumSource(value = Role.class, names = {"OPERATOR", "TECHNICIAN", "ADMIN"})
    void testAllowedRoles(Role role) throws Exception {
        PlanOf plan = planEndingOn(LocalDate.parse("2026-03-30"));
        clock.set(dueAt(plan.plan()).plus(Duration.ofDays(1)));

        assertThat(JsonPath.<List<String>>read(lateReturnsAs(role), "$[*].planId")).contains(plan.plan().getId());
    }

    @Test
    @DisplayName("A plan one day late owes 2.00 EUR from its deposit and gets the 48.00 EUR left back (BR-20)")
    void testOneDayLate() throws Exception {
        PlanOf plan = planEndingOn(LocalDate.parse("2026-03-30"));
        clock.set(dueAt(plan.plan()).plus(Duration.ofDays(1)));

        Map<String, Object> entry = entryOf(plan.plan().getId());
        assertThat(entry.get("daysLate")).isEqualTo(1);
        assertThat(entry.get("frameNumber")).isEqualTo(api.frameOf((String) entry.get("bikeId")));
        assertThat(new BigDecimal(entry.get("fine").toString())).isEqualByComparingTo("2.00");
        assertThat(new BigDecimal(entry.get("refund").toString())).isEqualByComparingTo("48.00");

        lateReturnJob.applyLateReturnFines();
        List<Map<String, Object>> fines = finesOf(plan.holder());
        assertThat(fines).hasSize(1);
        assertThat(fines.getFirst().get("type")).isEqualTo("LATE_RETURN");
        assertThat(new BigDecimal(fines.getFirst().get("amount").toString())).isEqualByComparingTo("2.00");
    }

    @Test
    @DisplayName("A plan 23h59m late owes nothing, so the daily job creates no fine (BR-20)")
    void testNotYetADayLate() throws Exception {
        PlanOf plan = planEndingOn(LocalDate.parse("2026-03-30"));
        clock.set(dueAt(plan.plan()).plus(Duration.ofHours(23)).plus(Duration.ofMinutes(59)));

        assertThat(entryOf(plan.plan().getId()).get("daysLate")).isEqualTo(0);
        lateReturnJob.applyLateReturnFines();
        assertThat(finesOf(plan.holder())).isEmpty();
    }

    @Test
    @DisplayName("A plan bike 29 days late is not yet forfeited: the plan stays ACTIVE (BR-20)")
    void testNotForfeitedBeforeThirtyDays() throws Exception {
        PlanOf plan = planEndingOn(LocalDate.parse("2026-03-30"));
        clock.set(dueAt(plan.plan()).plus(Duration.ofDays(29)));

        lateReturnJob.applyLateReturnFines();

        assertThat(entryOf(plan.plan().getId()).get("status")).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("A plan bike 30 days late forfeits the deposit and is flagged NOT_RETURNED for the operator (BR-20)")
    void testNotReturnedAfterThirtyDays() throws Exception {
        PlanOf plan = planEndingOn(LocalDate.parse("2026-03-30"));
        clock.set(dueAt(plan.plan()).plus(Duration.ofDays(30)));

        lateReturnJob.applyLateReturnFines();

        Map<String, Object> entry = entryOf(plan.plan().getId());
        assertThat(entry.get("status")).isEqualTo("NOT_RETURNED");
        assertThat(new BigDecimal(entry.get("fine").toString())).isEqualByComparingTo("50.00");
        assertThat(new BigDecimal(entry.get("refund").toString())).isEqualByComparingTo("0.00");
        List<Map<String, Object>> fines = finesOf(plan.holder());
        assertThat(fines).hasSize(1);
        assertThat(new BigDecimal(fines.getFirst().get("amount").toString())).isEqualByComparingTo("50.00");
        assertThat(fines.getFirst().get("reason")).isEqualTo("late return of 30 days");
    }

    @Test
    @DisplayName("A plan bike 30 days late forfeits its deposit and settles the capped late-return fine from it (BR-20)")
    void testDepositForfeitedAndFineTakenAfterThirtyDays() throws Exception {
        PlanOf plan = planEndingOn(LocalDate.parse("2026-03-30"));
        clock.set(dueAt(plan.plan()).plus(Duration.ofDays(30)));

        lateReturnJob.applyLateReturnFines();

        assertThat(jdbc.queryForObject("SELECT deposit_status FROM rental_plans WHERE id = ?", String.class,
            plan.plan().getId())).isEqualTo("FORFEITED");
        assertThat(finesOf(plan.holder()).getFirst().get("status")).isEqualTo("PAID");
    }

    @Test
    @DisplayName("A late-return fine is limited to the plan's own deposit, not a later change of the deposit rule (BR-20, BR-33)")
    void testLateReturnUsesThePlanDeposit() throws Exception {
        PlanOf plan = planEndingOn(LocalDate.parse("2026-03-30"));
        AppUser manager = api.user(Role.CLIENT_MANAGER);
        String originalDeposit = policy.rules().stream().filter(rule -> rule.key().equals("deposit"))
            .findFirst().orElseThrow().value();
        try {
            policy.change(manager.getEmail(), "deposit", "20.00");
            clock.set(dueAt(plan.plan()).plus(Duration.ofDays(15)));

            Map<String, Object> entry = entryOf(plan.plan().getId());

            assertThat(new BigDecimal(entry.get("fine").toString())).isEqualByComparingTo("30.00");
            assertThat(new BigDecimal(entry.get("refund").toString())).isEqualByComparingTo("20.00");
        } finally {
            policy.change(manager.getEmail(), "deposit", originalDeposit);
        }
    }

    @Test
    @DisplayName("Running the daily job twice keeps one fine per plan and only raises its amount (BR-20)")
    void testIdempotent() throws Exception {
        PlanOf plan = planEndingOn(LocalDate.parse("2026-03-30"));
        clock.set(dueAt(plan.plan()).plus(Duration.ofDays(2)));
        lateReturnJob.applyLateReturnFines();
        clock.set(dueAt(plan.plan()).plus(Duration.ofDays(3)));
        lateReturnJob.applyLateReturnFines();

        assertThat(finesOf(plan.holder())).hasSize(1);
        assertThat(jdbc.queryForObject("select count(*) from fines where plan_id = ?", Integer.class,
            plan.plan().getId())).isEqualTo(1);
        assertThat(new BigDecimal(finesOf(plan.holder()).getFirst().get("amount").toString()))
            .isEqualByComparingTo("6.00");
    }

    @Test
    @DisplayName("The daily job running concurrently with itself leaves one fine and no lost update (BR-20, BR-25)")
    void testConcurrentRuns() throws Exception {
        PlanOf plan = planEndingOn(LocalDate.parse("2026-03-30"));
        clock.set(dueAt(plan.plan()).plus(Duration.ofDays(2)));
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = pool.submit(() -> {
                start.await();
                lateReturnJob.applyLateReturnFines();
                return null;
            });
            Future<?> second = pool.submit(() -> {
                start.await();
                lateReturnJob.applyLateReturnFines();
                return null;
            });
            start.countDown();
            first.get();
            second.get();
        } finally {
            pool.shutdown();
        }

        assertThat(jdbc.queryForObject("select count(*) from fines where plan_id = ?", Integer.class,
            plan.plan().getId())).isEqualTo(1);
    }

    @Test
    @DisplayName("The sweep never charges a late-return fine: it comes out of the deposit (BR-20, BR-25)")
    void testSweepLeavesTheLateReturnFineToTheDeposit() throws Exception {
        PlanOf plan = planEndingOn(LocalDate.parse("2026-03-30"));
        clock.set(dueAt(plan.plan()).plus(Duration.ofDays(1)));
        lateReturnJob.applyLateReturnFines();
        String fine = jdbc.queryForObject("SELECT id FROM fines WHERE plan_id = ?", String.class,
            plan.plan().getId());
        mvc.perform(put("/api/me/payment-card").header("Authorization", api.bearer(plan.holder()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"cardToken\":\"tok_visa\"}"))
            .andExpect(status().isNoContent());

        payments.chargeOutstandingFines();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM payments WHERE fine_id = ?", Integer.class, fine))
            .isZero();
        assertThat(finesOf(plan.holder()).getFirst()).containsEntry("status", "UNPAID");
    }

    private record PlanOf(RentalPlan plan, AppUser holder) {
    }
}
