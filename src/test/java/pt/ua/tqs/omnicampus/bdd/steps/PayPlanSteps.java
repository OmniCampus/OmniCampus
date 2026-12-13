package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import pt.ua.tqs.omnicampus.integration.RecordingPaymentGateway;
import pt.ua.tqs.omnicampus.plans.application.PlanRules;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-52: the plan price and its refundable deposit are paid in one authorisation (BR-14), a decline
 * leaves the plan unpaid and the bike held, and the deposit goes back when the plan is closed (BR-25).
 */
public class PayPlanSteps {

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;
    private final PlanRules rules;
    private final PolicyService policy;
    private final RecordingPaymentGateway gateway;

    private String card = "tok_visa";
    private String planId;
    private JsonNode plan;
    private String error;

    public PayPlanSteps(ApiSession api, FleetFixture fleet, MutableClock clock, PlanRules rules, PolicyService policy,
                        RecordingPaymentGateway gateway) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
        this.rules = rules;
        this.policy = policy;
        this.gateway = gateway;
    }

    @After("@SCRUM-52")
    public void resetTheClock() {
        clock.reset();
    }

    @Given("the {string} plan costs {bigdecimal} EUR and the deposit is {bigdecimal} EUR")
    public void thePlanCostsAndTheDepositIs(String type, BigDecimal price, BigDecimal deposit) {
        assertThat(policy.planPrice(PlanType.valueOf(type))).isEqualByComparingTo(price);
        assertThat(policy.deposit()).isEqualByComparingTo(deposit);
    }

    @Given("the payment gateway does not answer")
    public void thePaymentGatewayDoesNotAnswer() {
        card = "tok_timeout_once";
    }

    @When("I confirm the plan and the payment gateway authorises {bigdecimal} EUR")
    public void iConfirmThePlanAndTheGatewayAuthorises(BigDecimal amount) {
        subscribe();
        confirm();
        assertThat(api.status()).isEqualTo(200);
        assertThat(gateway.charges(key())).singleElement()
            .satisfies(charge -> assertThat(charge.amount()).isEqualByComparingTo(amount));
        plan = api.json();
    }

    @When("I confirm the plan and the payment gateway declines the payment")
    public void iConfirmThePlanAndTheGatewayDeclines() {
        card = "tok_declined";
        subscribe();
        confirm();
        assertThat(api.status()).isEqualTo(409);
        plan = myPlan();
    }

    @When("I confirm the plan")
    public void iConfirmThePlan() {
        subscribe();
        confirm();
        assertThat(api.status()).isEqualTo(503);
        error = api.json().get("detail").asString();
    }

    @Then("the plan is {string}")
    public void thePlanIs(String status) {
        assertThat(plan.get("status").asString()).isEqualTo(status);
    }

    @Then("a deposit of {bigdecimal} EUR is recorded as held")
    public void aDepositIsRecordedAsHeld(BigDecimal amount) {
        assertThat(plan.get("depositAmount").asDouble()).isEqualTo(amount.doubleValue());
        assertThat(plan.get("depositStatus").asString()).isEqualTo("HELD");
    }

    @Then("the plan is not activated")
    public void thePlanIsNotActivated() {
        assertThat(plan.get("status").asString()).isEqualTo("PENDING_PAYMENT");
        assertThat(plan.get("depositStatus").isNull()).isTrue();
    }

    @Then("the bike stays reserved for me until my offer or subscription expires")
    public void theBikeStaysReservedForMe() {
        assertThat(fleet.bikeAsOperator(plan.get("bikeId").asString()).get("state").asString()).isEqualTo("RESERVED");
    }

    @Then("I am told to try again later")
    public void iAmToldToTryAgainLater() {
        assertThat(error).isEqualTo("payment gateway did not answer, try again later");
    }

    @Then("a retry never charges me twice")
    public void aRetryNeverChargesMeTwice() {
        confirm();
        assertThat(api.status()).isEqualTo(200);
        plan = api.json();
        assertThat(plan.get("status").asString()).isEqualTo("ACTIVE");
        assertThat(gateway.charges(key())).hasSize(1);
        assertThat(gateway.statuses(key())).hasSize(1);
    }

    @Given("my plan ended and the bike was returned with no unpaid fines")
    public void myPlanEndedAndTheBikeWasReturned() {
        subscribe();
        confirm();
        assertThat(api.status()).isEqualTo(200);
        plan = api.json();
        assertThat(fleet.bikeAsOperator(plan.get("bikeId").asString()).get("state").asString()).isNotEqualTo("IN_USE");
        // The first campus day after the last day of the plan.
        LocalDate end = LocalDate.parse(plan.get("endDate").asString());
        clock.set(end.plusDays(1).atTime(LocalTime.NOON).atZone(rules.timeZone()).toInstant());
    }

    @When("the plan is closed")
    public void thePlanIsClosed() {
        api.token(fleet.myToken());
        api.send("POST", "/api/plans/" + planId + "/close", null);
        assertThat(api.status()).isEqualTo(200);
        plan = api.json();
    }

    @Then("the deposit of {bigdecimal} EUR is refunded")
    public void theDepositIsRefunded(BigDecimal amount) {
        // Read again: the deposit goes back at the inspection of the returned bike, after the close (SCRUM-60).
        api.token(fleet.myToken());
        api.send("GET", "/api/plans", null);
        assertThat(api.json().get(0).get("depositStatus").asString()).isEqualTo("REFUNDED");
        assertThat(gateway.refunds("refund-" + key())).singleElement()
            .satisfies(refund -> assertThat(refund.amount()).isEqualByComparingTo(amount));
    }

    /** Asks for a SEMESTER plan of an e-bike, with the card the gateway answers to. */
    private void subscribe() {
        api.token(fleet.myToken());
        api.send("PUT", "/api/me/payment-card", Map.of("cardToken", card));
        assertThat(api.status()).isEqualTo(204);
        api.send("POST", "/api/plans", Map.of("planType", "SEMESTER", "bikeType", "E_BIKE"));
        assertThat(api.status()).isEqualTo(201);
        assertThat(api.json().get("outcome").asString()).isEqualTo("PENDING_PAYMENT");
        planId = api.json().get("plan").get("id").asString();
        plan = api.json().get("plan");
    }

    /** Confirms the plan: one charge of its price and deposit (BR-14). */
    private void confirm() {
        api.token(fleet.myToken());
        api.send("POST", "/api/plans/" + planId + "/payment", null);
    }

    private JsonNode myPlan() {
        api.token(fleet.myToken());
        api.send("GET", "/api/plans", null);
        assertThat(api.status()).isEqualTo(200);
        return api.json().get(0);
    }

    /** The idempotency key of the first charge of the plan (BR-25). */
    private String key() {
        return "plan-" + planId + "-0";
    }
}
