package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

public class BikeSteps {

    private final ApiSession api;

    // Terminal names and frame numbers are unique and the DB is shared across the run,
    // so the values in the Gherkin get a per-scenario suffix.
    private final String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    private final Map<String, String> terminalIds = new HashMap<>();
    private String frameNumber;
    private String bikeId;

    public BikeSteps(ApiSession api) {
        this.api = api;
    }

    @Given("the terminal {string} has a free dock")
    public void theTerminalHasAFreeDock(String name) {
        registerTerminal(name, 12);
    }

    @Given("the terminal {string} has no free dock")
    public void theTerminalHasNoFreeDock(String name) {
        registerTerminal(name, 1);
        registerBike("E_BIKE", "FULL-" + suffix, "SHORT", name);
        assertThat(api.status()).isEqualTo(201);
    }

    @Given("a bike with frame number {string} exists")
    public void aBikeWithFrameNumberExists(String frame) {
        registerTerminal("Depot", 12);
        frameNumber = frame + "-" + suffix;
        registerBike("E_BIKE", frameNumber, "SHORT", "Depot");
        assertThat(api.status()).isEqualTo(201);
    }

    @When("I register an {string} with frame number {string} for {string} use at {string}")
    public void iRegisterABike(String type, String frame, String usage, String terminal) {
        frameNumber = frame + "-" + suffix;
        registerBike(type, frameNumber, usage, terminal);
    }

    @When("I register another bike with that frame number")
    public void iRegisterAnotherBikeWithThatFrameNumber() {
        api.expectRejection("frame number already in use");
        registerBike("CARGO_BIKE", frameNumber, "PLAN", "Depot");
    }

    @When("I register a bike at {string}")
    public void iRegisterABikeAt(String terminal) {
        registerBike("E_BIKE", "NEW-" + suffix, "SHORT", terminal);
    }

    @Then("the bike is created in the state {string}")
    public void theBikeIsCreatedInTheState(String state) {
        assertThat(api.status()).isEqualTo(201);
        assertThat(api.json().get("frameNumber").asString()).isEqualTo(frameNumber);
        assertThat(api.json().get("state").asString()).isEqualTo(state);
        bikeId = api.json().get("id").asString();
    }

    @Then("it is not available until I activate it")
    public void itIsNotAvailableUntilIActivateIt() {
        // Only AVAILABLE bikes are offered (BR-04); activation is SCRUM-72.
        api.send("GET", "/api/bikes/" + bikeId, null);
        assertThat(api.status()).isEqualTo(200);
        assertThat(api.json().get("state").asString()).isNotEqualTo("AVAILABLE");
    }

    private void registerTerminal(String name, int docks) {
        api.send("POST", "/api/terminals",
            Map.of("name", name + " " + suffix, "docks", docks, "latitude", 40.6303, "longitude", -8.6575));
        assertThat(api.status()).isEqualTo(201);
        terminalIds.put(name, api.json().get("id").asString());
    }

    private void registerBike(String type, String frame, String usage, String terminal) {
        api.send("POST", "/api/bikes", Map.of(
            "frameNumber", frame, "type", type, "usage", usage, "terminalId", terminalIds.get(terminal)));
    }
}
