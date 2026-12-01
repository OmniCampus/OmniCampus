package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import tools.jackson.databind.JsonNode;

/**
 * SCRUM-42, the map of terminals. The steps only use the REST API the page uses: GET /api/terminals is the map.
 */
public class TerminalMapSteps {

    private static final String[] CAMPUS = {"Library", "Engineering", "Train Station", "Sports Complex", "Canteen"};
    private static final int DOCKS = 12;

    private final ApiSession api;
    private final FleetFixture fleet;
    private final Map<String, String> terminalIds = new LinkedHashMap<>();
    private final Map<String, double[]> locations = new LinkedHashMap<>();
    /** What the Given steps put in each terminal: the map must show these counts. */
    private final Map<String, Counts> counts = new LinkedHashMap<>();

    private JsonNode map;
    private long bikesBefore;
    private int freeDocksBefore;

    public TerminalMapSteps(ApiSession api, FleetFixture fleet) {
        this.api = api;
        this.fleet = fleet;
    }

    @Given("5 active terminals")
    public void fiveActiveTerminals() {
        for (int i = 0; i < CAMPUS.length; i++) {
            double latitude = 40.6280 + i * 0.001;
            double longitude = -8.6570 - i * 0.001;
            terminalIds.put(CAMPUS[i], fleet.terminal(CAMPUS[i], DOCKS, latitude, longitude));
            locations.put(CAMPUS[i], new double[] {latitude, longitude});
            counts.put(CAMPUS[i], new Counts(0, DOCKS, "EMPTY"));
        }
        // One terminal with a bike to take, so the counts are not all zero.
        fleet.availableBike("Library");
        counts.put("Library", new Counts(1, DOCKS - 1, "AVAILABLE"));
    }

    @Given("the terminal {string} has no available bike")
    public void theTerminalHasNoAvailableBike(String name) {
        terminalIds.put(name, fleet.terminal(name, DOCKS));
        // A bike in maintenance is docked but not offered (BR-04): it takes a dock, so one dock is not free.
        fleet.registerBike(name, "E_BIKE", "SHORT");
        counts.put(name, new Counts(0, DOCKS - 1, "EMPTY"));
    }

    @Given("the terminal {string} is full")
    public void theTerminalIsFull(String name) {
        // One dock and a bike on offer in it: nobody can return a bike, and the terminal is not empty either.
        terminalIds.put(name, fleet.terminal(name, 1));
        fleet.availableBike(name);
        counts.put(name, new Counts(1, 0, "FULL"));
    }

    @Given("I have the map open")
    public void iHaveTheMapOpen() {
        openTheMap();
    }

    @Given("the terminal {string} was deactivated by the operator")
    public void theTerminalWasDeactivated(String name) {
        String id = fleet.terminal(name);
        terminalIds.put(name, id);
        assertThat(fleet.deactivateTerminal(id)).as("terminal deactivated").isEqualTo(200);
    }

    @When("I open the map")
    public void iOpenTheMap() {
        openTheMap();
    }

    /**
     * A user takes one bike from the terminal and docks it back there. The counts are read before the trip, so the
     * next read must show the docked bike; the API has no delay of its own.
     */
    @When("a bike is returned to the terminal {string}")
    public void aBikeIsReturnedToTheTerminal(String name) {
        terminalIds.put(name, fleet.terminal(name));
        openTheMap();
        JsonNode before = marker(name);
        assertThat(before).as("the terminal is on the open map").isNotNull();
        bikesBefore = before.get("availableBikes").asLong();
        freeDocksBefore = before.get("freeDocks").asInt();

        fleet.availableBike(name);
        fleet.startMyRide();
        JsonNode ended = fleet.endMyRide(name);
        assertThat(ended.get("status").asString()).as("the ride is closed").isEqualTo("ENDED");
        assertThat(ended.get("toTerminalId").asString()).as("the bike is docked at the terminal")
            .isEqualTo(terminalIds.get(name));
    }

    @Then("I see {int} markers, each at its terminal's location")
    public void iSeeMarkersAtTheirLocation(int markers) {
        assertThat(terminalIds).as("the terminals of this scenario").hasSize(markers);
        // The database is shared by the whole run, so the map also holds the terminals of other scenarios and an
        // exact total count cannot be asserted: what can be asserted is that each of this scenario's terminals is
        // there exactly once and that no id is drawn twice.
        List<String> ids = mapIds();
        assertThat(ids).as("markers on the map").doesNotHaveDuplicates();
        for (String name : terminalIds.keySet()) {
            assertThat(ids).as("one marker for %s", name).containsOnlyOnce(terminalIds.get(name));
        }
        for (Map.Entry<String, double[]> location : locations.entrySet()) {
            JsonNode marker = marker(location.getKey());
            assertThat(marker.get("latitude").asDouble()).as("%s latitude", location.getKey())
                .isEqualTo(location.getValue()[0]);
            assertThat(marker.get("longitude").asDouble()).as("%s longitude", location.getKey())
                .isEqualTo(location.getValue()[1]);
        }
    }

    @Then("each marker shows the number of available bikes and of free docks")
    public void eachMarkerShowsTheCounts() {
        assertThat(counts.keySet()).as("terminals with an expected count").isEqualTo(terminalIds.keySet());
        for (Map.Entry<String, Counts> expected : counts.entrySet()) {
            String name = expected.getKey();
            JsonNode marker = marker(name);
            assertThat(marker).as("%s on the map", name).isNotNull();
            assertThat(marker.get("availableBikes").asLong()).as("%s available bikes", name)
                .isEqualTo(expected.getValue().bikes());
            assertThat(marker.get("freeDocks").asInt()).as("%s free docks", name)
                .isEqualTo(expected.getValue().docks());
            assertThat(marker.get("availability").asString()).as("%s occupancy", name)
                .isEqualTo(expected.getValue().availability());
        }
    }

    @Then("{string} is marked as empty and {string} as full")
    public void markedAsEmptyAndFull(String empty, String full) {
        assertThat(marker(empty)).as("%s on the map", empty).isNotNull();
        assertThat(marker(full)).as("%s on the map", full).isNotNull();
        assertThat(marker(empty).get("availability").asString()).as("%s occupancy", empty).isEqualTo("EMPTY");
        assertThat(marker(full).get("availability").asString()).as("%s occupancy", full).isEqualTo("FULL");
    }

    /**
     * The API reflects a returned bike at once, which is what this step checks. The 30 seconds of the feature file
     * are the refresh interval of the page, a property of the map page and not of the backend; the frontend test
     * covers that interval.
     */
    @Then("the counts of {string} are updated within {int} seconds")
    public void theCountsAreUpdatedWithin(String name, int seconds) {
        openTheMap();
        JsonNode marker = marker(name);
        assertThat(marker).as("the terminal the next refresh within %d seconds will show", seconds).isNotNull();
        assertThat(marker.get("availableBikes").asLong()).as("available bikes after the return")
            .isEqualTo(bikesBefore + 1);
        assertThat(marker.get("freeDocks").asInt()).as("free docks after the return").isEqualTo(freeDocksBefore - 1);
    }

    @Then("{string} is not shown")
    public void isNotShown(String name) {
        assertThat(terminalIds).as("terminals of this scenario").containsKey(name);
        assertThat(mapIds()).as("markers on the map").doesNotContain(terminalIds.get(name));
        assertThat(marker(name)).as("%s on the map", name).isNull();
    }

    /** Reads the map as an end user, who sees only the terminals they can use. */
    private void openTheMap() {
        api.token(fleet.myToken());
        api.send("GET", "/api/terminals", null);
        assertThat(api.status()).as("the map").isEqualTo(200);
        map = api.json();
    }

    private List<String> mapIds() {
        List<String> ids = new ArrayList<>();
        for (JsonNode t : map) {
            ids.add(t.get("id").asString());
        }
        return ids;
    }

    /** The marker of this scenario's terminal, or null when the map does not show it; never registers anything. */
    private JsonNode marker(String name) {
        String id = terminalIds.get(name);
        if (id == null) {
            return null;
        }
        for (JsonNode t : map) {
            if (t.get("id").asString().equals(id)) {
                return t;
            }
        }
        return null;
    }

    /** What a Given step put in a terminal: the bikes on offer, the free docks, and the state that follows. */
    private record Counts(long bikes, int docks, String availability) {
    }
}
