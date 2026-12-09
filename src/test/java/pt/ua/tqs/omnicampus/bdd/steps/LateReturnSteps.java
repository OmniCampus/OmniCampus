package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import pt.ua.tqs.omnicampus.payments.application.FineRules;
import pt.ua.tqs.omnicampus.plans.application.LateReturnJob;
import pt.ua.tqs.omnicampus.plans.application.PlanRules;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;
import tools.jackson.databind.JsonNode;

/** Steps of SCRUM-58. The plan dates are campus days, as in SCRUM-51. */
public class LateReturnSteps {

    private static final String DOCK = "Late returns";

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;
    private final PlanRules planRules;
    private final FineRules fineRules;
    private final PolicyService policy;
    private final LateReturnJob lateReturns;

    private String planId;
    private LocalDate endDate;
    private int daysLate;
    private JsonNode lateReturnsView;

    public LateReturnSteps(ApiSession api, FleetFixture fleet, MutableClock clock, PlanRules planRules,
                           FineRules fineRules, PolicyService policy, LateReturnJob lateReturns) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
        this.planRules = planRules;
        this.fineRules = fineRules;
        this.policy = policy;
        this.lateReturns = lateReturns;
    }

    @After("@SCRUM-58")
    public void resetTheClock() {
        clock.reset();
    }

    @Given("the deposit is {bigdecimal} EUR and the late-return fine is {bigdecimal} EUR per day")
    public void theRulesAre(BigDecimal deposit, BigDecimal perDay) {
        assertThat(policy.deposit()).isEqualByComparingTo(deposit);
        assertThat(fineRules.lateReturnPerDay()).isEqualByComparingTo(perDay);
    }

    @Given("a monthly plan of a plan bike starting on {string}")
    public void aMonthlyPlanOfAPlanBikeStartingOn(String start) {
        clock.set(LocalDate.parse(start).atTime(LocalTime.of(10, 0)).atZone(planRules.timeZone()).toInstant());
        fleet.noFreePlanBike("E_BIKE");
        fleet.registerBike(DOCK, "E_BIKE", "PLAN");
        fleet.activate(fleet.bike());
        api.token(fleet.myToken());
        api.send("PUT", "/api/me/payment-card", Map.of("cardToken", "tok_visa"));
        assertThat(api.status()).as("card registered").isEqualTo(204);
        api.send("POST", "/api/plans", Map.of("planType", "MONTH", "bikeType", "E_BIKE"));
        assertThat(api.status()).as("plan subscribed").isEqualTo(201);
        assertThat(api.json().get("outcome").asString()).isEqualTo("PENDING_PAYMENT");
        JsonNode plan = api.json().get("plan");
        assertThat(plan.get("bikeId").asString()).isEqualTo(fleet.bike());
        planId = plan.get("id").asString();
        endDate = LocalDate.parse(plan.get("endDate").asString());
        api.send("POST", "/api/plans/" + planId + "/payment", null);
        assertThat(api.status()).as("plan paid").isEqualTo(200);
    }

    @When("the plan bike is {int} days late")
    public void thePlanBikeIsDaysLate(int days) {
        moveTo(days);
        lateReturnsView = operatorView();
    }

    @When("the plan bike is {int} days late and the daily job runs")
    public void thePlanBikeIsDaysLateAndTheDailyJobRuns(int days) {
        moveTo(days);
        lateReturns.applyLateReturnFines();
        lateReturnsView = operatorView();
    }

    @Then("the late-return fine is {bigdecimal} EUR and the refund is {bigdecimal} EUR")
    public void theLateReturnFineIsAndTheRefundIs(BigDecimal fine, BigDecimal refund) {
        JsonNode entry = entry();
        assertThat(entry.get("daysLate").asInt()).isEqualTo(daysLate);
        assertThat(entry.get("fine").decimalValue()).isEqualByComparingTo(fine);
        assertThat(entry.get("refund").decimalValue()).isEqualByComparingTo(refund);
    }

    @Then("the deposit is forfeited")
    public void theDepositIsForfeited() {
        JsonNode entry = entry();
        assertThat(entry.get("fine").decimalValue()).isEqualByComparingTo(policy.deposit());
        assertThat(entry.get("refund").decimalValue()).isEqualByComparingTo("0.00");
    }

    @Then("the plan is flagged {string} for the operator")
    public void thePlanIsFlaggedForTheOperator(String status) {
        assertThat(entry().get("status").asString()).isEqualTo(status);
    }

    @Then("my fines list a late-return fine of {bigdecimal} EUR")
    public void myFinesListALateReturnFineOf(BigDecimal amount) {
        api.token(fleet.myToken());
        api.send("GET", "/api/fines", null);
        assertThat(api.status()).isEqualTo(200);
        JsonNode mine = null;
        for (JsonNode fine : api.json()) {
            if (planId.equals(fine.get("planId").asString())) {
                mine = fine;
            }
        }
        assertThat(mine).as("late-return fine of plan %s", planId).isNotNull();
        assertThat(mine.get("type").asString()).isEqualTo("LATE_RETURN");
        assertThat(mine.get("amount").decimalValue()).isEqualByComparingTo(amount);
    }

    private void moveTo(int days) {
        daysLate = days;
        clock.set(dueAt(endDate).plus(Duration.ofDays(days)));
    }

    private static Instant dueAt(LocalDate lastDay) {
        return lastDay.plusDays(1).atStartOfDay(ZoneId.of("Europe/Lisbon")).toInstant();
    }

    /** The late returns as an operator of the scenario sees them. */
    private JsonNode operatorView() {
        api.token(fleet.tokenFor(fleet.newUser(Role.OPERATOR, "Late Operator").getEmail(), Role.OPERATOR));
        api.send("GET", "/api/operator/late-returns", null);
        assertThat(api.status()).isEqualTo(200);
        return api.json();
    }

    private JsonNode entry() {
        for (JsonNode entry : lateReturnsView) {
            if (planId.equals(entry.get("planId").asString())) {
                return entry;
            }
        }
        throw new AssertionError("plan " + planId + " is not in the late returns");
    }
}
