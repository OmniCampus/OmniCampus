package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import tools.jackson.databind.JsonNode;

/** Steps of SCRUM-43: an end user opens a terminal and reads its bikes and free docks. */
public class TerminalDetailsSteps {

    private final ApiSession api;
    private final FleetFixture fleet;

    private JsonNode details;
    private String listedId;

    public TerminalDetailsSteps(ApiSession api, FleetFixture fleet) {
        this.api = api;
        this.fleet = fleet;
    }

    @Given("the terminal {string} has an {string} with {int}% of battery and a {string} with {int}%")
    public void theTerminalHasBikes(String terminal, String firstType, int firstBattery, String secondType,
                                    int secondBattery) {
        dockedBike(terminal, firstType, firstBattery);
        dockedBike(terminal, secondType, secondBattery);
    }

    @Given("the terminal {string} with {int} docks holds {int} bikes")
    public void theTerminalWithDocksHoldsBikes(String terminal, int docks, int bikes) {
        fleet.terminal(terminal, docks);
        for (int i = 0; i < bikes; i++) {
            fleet.registerBike(terminal, "E_BIKE", "SHORT");
        }
    }

    @Given("the terminal {string} is in the list of terminals")
    public void theTerminalIsInTheListOfTerminals(String terminal) {
        fleet.terminal(terminal);
        api.token(fleet.myToken());
        api.send("GET", "/api/terminals", null);
        JsonNode listed = fleet.listedTerminal(terminal);
        assertThat(listed).as("terminal in the list").isNotNull();
        listedId = listed.get("id").asString();
    }

    @When("I open the details of {string}")
    public void iOpenTheDetailsOf(String terminal) {
        open(fleet.terminal(terminal));
    }

    @When("I open the details of {string} from the list")
    public void iOpenTheDetailsOfFromTheList(String terminal) {
        open(listedId);
    }

    @Then("the {string} is listed with {int}% of battery as {string}")
    public void theBikeIsListedAs(String type, int battery, String offer) {
        JsonNode bike = bikeOfType(type);
        assertThat(bike.get("batteryPct").asInt()).isEqualTo(battery);
        assertThat(bike.get("offer").asString()).isEqualTo(offer);
    }

    @Then("only the {string} can be reserved")
    public void onlyTheCanBeReserved(String type) {
        // Only an AVAILABLE bike can be reserved (BR-04); the server decides it, the page shows it.
        details.get("bikes").forEach(bike -> assertThat("AVAILABLE".equals(bike.get("offer").asString()))
            .as("reservable " + bike.get("type").asString())
            .isEqualTo(bike.get("type").asString().equals(type)));
    }

    @Then("the details show {int} free dock")
    public void theDetailsShowFreeDock(int freeDocks) {
        assertThat(details.get("freeDocks").asInt()).isEqualTo(freeDocks);
    }

    @Then("I see the details of {string}")
    public void iSeeTheDetailsOf(String terminal) {
        assertThat(details.get("id").asString()).isEqualTo(fleet.terminal(terminal));
        assertThat(details.get("name").asString()).startsWith(terminal);
        assertThat(details.get("bikes").isArray()).isTrue();
    }

    /**
     * A short-use bike of this type docked at the terminal, in service and reporting this battery now; a docked bike
     * below 100 % reports that it charges (BR-10).
     */
    private void dockedBike(String terminal, String type, int battery) {
        String bike = fleet.registerBike(terminal, type, "SHORT");
        fleet.activate(bike);
        fleet.report(bike, battery, battery < 100, terminal, fleet.now());
    }

    private void open(String terminalId) {
        api.token(fleet.myToken());
        api.send("GET", "/api/terminals/" + terminalId, null);
        assertThat(api.status()).isEqualTo(200);
        details = api.json();
    }

    private JsonNode bikeOfType(String type) {
        for (JsonNode bike : details.get("bikes")) {
            if (bike.get("type").asString().equals(type)) {
                return bike;
            }
        }
        throw new AssertionError("no " + type + " in the details of the terminal");
    }
}
