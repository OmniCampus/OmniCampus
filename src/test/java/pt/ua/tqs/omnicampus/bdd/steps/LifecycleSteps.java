package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

/** Steps of SCRUM-72: the operator's lifecycle commands, through the API. */
public class LifecycleSteps {

    /** The command that moves a bike to each state. */
    private static final Map<String, String> COMMANDS = Map.of(
        "AVAILABLE", "activate",
        "MAINTENANCE", "deactivate",
        "RETIRED", "retire");

    private final ApiSession api;
    private final FleetFixture fleet;
    private final BikeStateSteps states;

    public LifecycleSteps(ApiSession api, FleetFixture fleet) {
        this.api = api;
        this.fleet = fleet;
        this.states = new BikeStateSteps(api, fleet);
    }

    @Given("a bike in the state {string} with no open ticket")
    public void aBikeInTheStateWithNoOpenTicket(String state) {
        states.aBikeInTheState(state);
    }

    @Given("a bike in the state {string} with an open ticket")
    public void aBikeInTheStateWithAnOpenTicket(String state) {
        states.aBikeInTheState(state);
        api.token(fleet.operatorToken());
        api.send("POST", "/api/tickets", Map.of("bikeId", fleet.bike(), "severity", "NORMAL"));
        assertThat(api.status()).isEqualTo(201);
    }

    @When("I activate it")
    public void iActivateIt() {
        api.expectRejection("bike has an open ticket");
        api.afterRejection(() -> theStateIs("MAINTENANCE"));
        fleet.command(fleet.bike(), "activate");
    }

    @When("I try to move it to {string}")
    public void iTryToMoveItTo(String state) {
        fleet.command(fleet.bike(), COMMANDS.get(state));
    }

    @Then("its state is {string}")
    public void itsStateIs(String state) {
        assertThat(api.status()).isEqualTo(200);
        theStateIs(state);
    }

    @Then("the operation is rejected and the state stays {string}")
    public void theOperationIsRejectedAndTheStateStays(String state) {
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.contentType()).startsWith("application/problem+json");
        assertThat(api.json().get("detail").asString()).startsWith("cannot move a bike from " + state);
        theStateIs(state);
    }

    private void theStateIs(String state) {
        assertThat(fleet.bikeAsOperator(fleet.bike()).get("state").asString()).isEqualTo(state);
    }
}
