package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import pt.ua.tqs.omnicampus.service.ReservationRules;
import tools.jackson.databind.JsonNode;

/** Steps of SCRUM-54: users ask for plans through the API and follow their place in the waiting list. */
public class WaitingListSteps {

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;
    private final ReservationRules rules;
    private JsonNode request;

    public WaitingListSteps(ApiSession api, FleetFixture fleet, MutableClock clock, ReservationRules rules) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
        this.rules = rules;
    }

    @After("@SCRUM-54")
    public void resetTheClock() {
        clock.reset();
    }

    @When("I ask for a {string} plan with an {string}")
    public void iAskForAPlanWithAn(String plan, String bikeType) {
        askForPlan(fleet.myToken(), plan, bikeType);
    }

    @Then("my request is registered with the status {string}")
    public void myRequestIsRegisteredWithTheStatus(String status) {
        assertThat(api.status()).isEqualTo(201);
        assertThat(api.json().get("outcome").asString()).isEqualTo("WAITING");
        request = api.json().get("waitingRequest");
        assertThat(request.get("status").asString()).isEqualTo(status);
    }

    @Then("I am shown my position in the list")
    public void iAmShownMyPositionInTheList() {
        long position = request.get("position").asLong();
        assertThat(position).isPositive();
        api.token(fleet.myToken());
        api.send("GET", "/api/waiting-list-requests", null);
        assertThat(api.json().get(0).get("id").asString()).isEqualTo(request.get("id").asString());
        assertThat(api.json().get(0).get("position").asLong()).isEqualTo(position);
        // Whoever asks next for the same bike type waits behind me (BR-17).
        askForPlan(fleet.tokenFor(fleet.newEndUser(), Role.END_USER), "MONTH", request.get("bikeType").asString());
        assertThat(api.json().get("waitingRequest").get("position").asLong()).isEqualTo(position + 1);
    }

    @Given("I already have a waiting request")
    public void iAlreadyHaveAWaitingRequest() {
        fleet.noFreePlanBike("E_BIKE");
        iAskForAPlanWithAn("SEMESTER", "E_BIKE");
        myRequestIsRegisteredWithTheStatus("WAITING");
    }

    @When("I ask for another plan")
    public void iAskForAnotherPlan() {
        iAskForAPlanWithAn("YEAR", "E_BIKE");
    }

    @Then("the request is rejected")
    public void theRequestIsRejected() {
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.contentType()).startsWith("application/problem+json");
        assertThat(api.json().get("detail").asString()).isEqualTo("user already has an active plan or waiting request");
    }

    @Given("I have an unpaid fine")
    public void iHaveAnUnpaidFine() {
        // A ride returned 20 minutes late is fined for overtime (BR-19), and the fine is unpaid until paid (SCRUM-61).
        // The scenario's time is kept, since reservation scenarios fix it (SCRUM-45).
        Instant scenarioTime = clock.instant();
        Instant start = scenarioTime.minus(Duration.ofHours(3));
        clock.set(start);
        fleet.availableBike("Library");
        fleet.startMyRide();
        clock.set(start.plus(rules.maxDuration()).plus(Duration.ofMinutes(20)));
        fleet.endMyRide("Engineering");
        clock.set(scenarioTime);
        api.send("GET", "/api/fines", null);
        assertThat(api.json().get(0).get("status").asString()).isEqualTo("UNPAID");
    }

    @When("I ask for a plan")
    public void iAskForAPlan() {
        // A free plan bike, so that only the fine can stand in the way.
        fleet.activate(fleet.registerBike("Plans", "E_BIKE", "PLAN"));
        iAskForAPlanWithAn("MONTH", "E_BIKE");
    }

    @Then("the request is rejected until the fine is paid")
    public void theRequestIsRejectedUntilTheFineIsPaid() {
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.json().get("detail").asString()).isEqualTo("unpaid fines");
        api.send("GET", "/api/plans", null);
        assertThat(api.json().size()).isZero();
        api.send("GET", "/api/waiting-list-requests", null);
        assertThat(api.json().size()).isZero();
    }

    private void askForPlan(String token, String plan, String bikeType) {
        api.token(token);
        api.send("POST", "/api/plans", Map.of("planType", plan, "bikeType", bikeType));
    }
}
