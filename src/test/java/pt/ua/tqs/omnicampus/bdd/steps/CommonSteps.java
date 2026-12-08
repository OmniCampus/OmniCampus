package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import io.cucumber.java.After;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.integration.MutableClock;

public class CommonSteps {

    /** HTTP status of each rejection message used in the acceptance criteria. */
    private static final Map<String, Integer> REJECTION_STATUS = Map.of(
        "email already in use", 409,
        "email domain not allowed", 400,
        "terminal is full", 409);

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;

    public CommonSteps(ApiSession api, FleetFixture fleet, MutableClock clock) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
    }

    /** Every scenario starts from the system time, whatever the clock a scenario set for its own times. */
    @After
    public void resetTheClock() {
        clock.reset();
    }

    /** Deactivates what the scenario is about: a terminal (SCRUM-70) or a bike (SCRUM-72). */
    @When("I deactivate it")
    public void iDeactivateIt() {
        fleet.deactivateIt();
    }

    @Then("the response status is {int}")
    public void theResponseStatusIs(int expected) {
        assertThat(api.status()).isEqualTo(expected);
    }

    @Then("the registration is rejected")
    public void theRegistrationIsRejected() {
        assertThat(api.expectedRejection()).as("the rejection this scenario expects").isNotNull();
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.contentType()).startsWith("application/problem+json");
        assertThat(api.json().get("detail").asString()).isEqualTo(api.expectedRejection());
    }

    /**
     * A business rule refused the operation: the status the When step expects, 409 by default, with Problem Details,
     * the message the When step expects if it set one, and the checks it registered that nothing changed.
     */
    @Then("the operation is rejected")
    public void theOperationIsRejected() {
        assertThat(api.status()).isEqualTo(api.expectedStatus());
        assertThat(api.contentType()).startsWith("application/problem+json");
        if (api.expectedRejection() != null) {
            assertThat(api.json().get("detail").asString()).isEqualTo(api.expectedRejection());
        }
        api.rejectionChecks().forEach(Runnable::run);
    }

    @Then("the registration is rejected with the message {string}")
    public void theRegistrationIsRejectedWithTheMessage(String message) {
        assertThat(REJECTION_STATUS).as("known rejection message").containsKey(message);
        assertThat(api.status()).isEqualTo(REJECTION_STATUS.get(message));
        assertThat(api.json().get("detail").asString()).isEqualTo(message);
    }
}
