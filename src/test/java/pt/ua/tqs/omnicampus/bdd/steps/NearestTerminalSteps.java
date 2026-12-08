package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.integration.ApiFixture;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-44. The scenario's spot is a random point far from the campus, and its terminals have a single
 * dock each, so one docked bike makes a terminal full.
 */
public class NearestTerminalSteps {

    private final ApiSession api;
    private final FleetFixture fleet;

    private double latitude;
    private double longitude;

    public NearestTerminalSteps(ApiSession api, FleetFixture fleet) {
        this.api = api;
        this.fleet = fleet;
    }

    @Given("I am at a spot with the terminals {string} {int} m, {string} {int} m and {string} {int} m away")
    public void iAmAtASpotWithTheTerminals(String first, int firstMeters, String second, int secondMeters, String third,
                                           int thirdMeters) {
        latitude = ThreadLocalRandom.current().nextDouble(-50, -10);
        longitude = ThreadLocalRandom.current().nextDouble(-170, 170);
        fleet.terminal(first, 1, latitude + firstMeters * ApiFixture.METRE_IN_DEGREES, longitude);
        fleet.terminal(second, 1, latitude + secondMeters * ApiFixture.METRE_IN_DEGREES, longitude);
        fleet.terminal(third, 1, latitude + thirdMeters * ApiFixture.METRE_IN_DEGREES, longitude);
    }

    @Given("{string} has an available {string} and {string} has none")
    public void hasAnAvailableAndHasNone(String terminal, String type, String empty) {
        String bike = fleet.registerBike(terminal, type, "SHORT");
        fleet.activate(bike);
        fleet.report(bike, FleetFixture.CHARGED, false, terminal, fleet.now());
        assertThat(listed(empty).get("availableBikes").asLong()).isZero();
    }

    @Given("{string} has no free dock")
    public void hasNoFreeDock(String terminal) {
        fleet.registerBike(terminal, "E_BIKE", "SHORT");
        assertThat(listed(terminal).get("freeDocks").asInt()).isZero();
    }

    @When("I look for the terminals nearest to me")
    public void iLookForTheTerminalsNearestToMe() {
        nearest("latitude=%s&longitude=%s".formatted(latitude, longitude));
    }

    @When("I look for the nearest terminal with an available {string}")
    public void iLookForTheNearestTerminalWithAnAvailable(String type) {
        nearest("latitude=%s&longitude=%s&need=BIKE&type=%s".formatted(latitude, longitude, type));
    }

    @When("I look for the nearest terminal with a free dock")
    public void iLookForTheNearestTerminalWithAFreeDock() {
        nearest("latitude=%s&longitude=%s&need=DOCK".formatted(latitude, longitude));
    }

    @When("I do not share my location and choose {string} as the starting terminal")
    public void iChooseAsTheStartingTerminal(String terminal) {
        nearest("from=" + fleet.terminal(terminal));
    }

    @Then("they are listed in the order {string}, {string}, {string}")
    public void theyAreListedInTheOrder(String first, String second, String third) {
        assertThat(listedIds()).startsWith(fleet.terminal(first), fleet.terminal(second), fleet.terminal(third));
        List<Long> distances = new ArrayList<>();
        api.json().forEach(t -> distances.add(t.get("distanceMeters").asLong()));
        assertThat(distances).isSorted();
    }

    @Then("the nearest is {string}")
    public void theNearestIs(String terminal) {
        assertThat(listedIds()).first().isEqualTo(fleet.terminal(terminal));
    }

    /** The terminal as the map lists it. */
    private JsonNode listed(String terminal) {
        api.token(fleet.myToken());
        api.send("GET", "/api/terminals", null);
        return fleet.listedTerminal(terminal);
    }

    private void nearest(String query) {
        api.token(fleet.myToken());
        api.send("GET", "/api/terminals/nearest?" + query, null);
        assertThat(api.status()).isEqualTo(200);
    }

    private List<String> listedIds() {
        List<String> ids = new ArrayList<>();
        api.json().forEach(t -> ids.add(t.get("id").asString()));
        return ids;
    }
}
