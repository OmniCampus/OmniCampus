package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import pt.ua.tqs.omnicampus.integration.RecordingPaymentGateway;
import pt.ua.tqs.omnicampus.payments.application.FineRules;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-61. The user registers a test card of the simulated gateway and is fined for overtime (BR-19); the
 * steps act through the API and check what the gateway, the external system, was asked to charge.
 */
public class PayFineSteps {

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;
    private final FineRules rules;
    private final RecordingPaymentGateway gateway;

    private String fineId;

    public PayFineSteps(ApiSession api, FleetFixture fleet, MutableClock clock, FineRules rules,
                        RecordingPaymentGateway gateway) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
        this.rules = rules;
        this.gateway = gateway;
    }

    @After("@SCRUM-61")
    public void resetTheClock() {
        clock.reset();
    }

    @Given("I have a card registered with the payment gateway")
    public void iHaveACardRegistered() {
        registerCard("tok_visa");
    }

    @When("a fine of {bigdecimal} EUR is created")
    public void aFineOfEurIsCreated(BigDecimal amount) {
        // One minute into the last block of 15 minutes that makes the amount (BR-19).
        long blocks = amount.divide(rules.overtimePerBlock(), 0, RoundingMode.UNNECESSARY).longValueExact();
        rideEndedLate((blocks - 1) * rules.overtimeBlock().toMinutes() + 1);
    }

    @Then("the gateway is asked to charge {bigdecimal} EUR")
    public void theGatewayIsAskedToCharge(BigDecimal amount) {
        assertThat(gateway.charges(firstKey())).singleElement()
            .satisfies(charge -> assertThat(charge.amount()).isEqualByComparingTo(amount));
    }

    @Then("the fine is {string} when the charge is authorised")
    public void theFineIsWhenTheChargeIsAuthorised(String status) {
        assertThat(myFine().get("status").asString()).isEqualTo(status);
    }

    @When("the payment gateway declines the charge of a fine")
    public void thePaymentGatewayDeclinesTheChargeOfAFine() {
        registerCard("tok_declined");
        rideEndedLate(20);
    }

    @Then("the fine is {string}")
    public void theFineIs(String status) {
        assertThat(myFine().get("status").asString()).isEqualTo(status);
    }

    /**
     * The dashboard lists the unpaid fine as payable, which is what shows its Pay button (ActivityPage), and paying it
     * through the endpoint that button calls marks it PAID.
     */
    @Then("it appears in my dashboard with a pay action")
    public void itAppearsInMyDashboardWithAPayAction() {
        assertThat(myFine().get("status").asString()).isEqualTo("UNPAID");
        api.token(fleet.myToken());
        api.send("GET", "/api/me/activity", null);
        assertThat(api.status()).isEqualTo(200);
        JsonNode movement = null;
        for (JsonNode candidate : api.json().get("money")) {
            if (fineId.equals(candidate.get("id").asString())) {
                movement = candidate;
            }
        }
        assertThat(movement).as("the fine in the dashboard").isNotNull();
        assertThat(movement.get("status").asString()).isEqualTo("UNPAID");
        assertThat(movement.get("payable").asBoolean()).isTrue();
        registerCard("tok_visa");
        pay();
        assertThat(api.status()).isEqualTo(200);
        assertThat(myFine().get("status").asString()).isEqualTo("PAID");
    }

    @Given("the first payment attempt of a fine timed out")
    public void theFirstPaymentAttemptOfAFineTimedOut() {
        registerCard("tok_timeout_once");
        rideEndedLate(20);
        assertThat(myFine().get("status").asString()).isEqualTo("UNPAID");
    }

    @When("I pay the fine again")
    public void iPayTheFineAgain() {
        pay();
        assertThat(api.status()).isEqualTo(200);
    }

    @Then("I am charged only once")
    public void iAmChargedOnlyOnce() {
        assertThat(gateway.charges(firstKey())).hasSize(1);
        assertThat(gateway.statuses(firstKey())).hasSize(1);
        assertThat(myFine().get("status").asString()).isEqualTo("PAID");
    }

    private void registerCard(String token) {
        api.token(fleet.myToken());
        api.send("PUT", "/api/me/payment-card", Map.of("cardToken", token));
        assertThat(api.status()).isEqualTo(204);
    }

    /** An immediate ride ended {@code minutes} after it was due: it creates an overtime fine (BR-19). */
    private void rideEndedLate(long minutes) {
        clock.set(Instant.now().truncatedTo(ChronoUnit.MINUTES));
        fleet.availableBike("Library");
        fleet.startMyRide();
        clock.set(Instant.parse(api.json().get("dueAt").asString()).plus(Duration.ofMinutes(minutes)));
        fleet.endMyRide("Engineering");
        fineId = myFine().get("id").asString();
    }

    private void pay() {
        api.token(fleet.myToken());
        api.send("POST", "/api/fines/" + fineId + "/payment", null);
    }

    private JsonNode myFine() {
        api.token(fleet.myToken());
        api.send("GET", "/api/fines", null);
        assertThat(api.status()).isEqualTo(200);
        return api.json().get(0);
    }

    /** The idempotency key of the first charge of the fine: until a decline, every attempt uses it. */
    private String firstKey() {
        return PaymentAttempts.fineKey(fineId, 0);
    }
}
