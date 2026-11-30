package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.service.ChargingRules;
import tools.jackson.databind.JsonNode;

/** Steps of SCRUM-49: the simulator's readings are sent through the telemetry port, at chosen times. */
public class ChargingSteps {

    private static final String DOCK = "Charging";

    private final ApiSession api;
    private final FleetFixture fleet;
    private final ChargingRules charging;
    private String terminal = DOCK;
    private int startBattery;

    public ChargingSteps(ApiSession api, FleetFixture fleet, ChargingRules charging) {
        this.api = api;
        this.fleet = fleet;
        this.charging = charging;
    }

    @Given("a bike docked at the terminal {string} with {int}% of battery")
    public void aBikeDockedAtTheTerminalWithBattery(String name, int battery) {
        terminal = name;
        dockedBike(battery, Duration.ofMinutes(30));
    }

    @When("telemetry reports it charging for {int} minutes")
    public void telemetryReportsItChargingFor(int minutes) {
        // One reading every 10 minutes, each 5 points higher, the last one now.
        for (int ago = minutes - 10, battery = startBattery + 5; ago >= 0; ago -= 10, battery += 5) {
            fleet.report(fleet.bike(), battery, true, terminal, fleet.now().minus(Duration.ofMinutes(ago)));
        }
    }

    @Then("the bike shows a higher battery level and the state {string}")
    public void theBikeShowsAHigherBatteryLevelAndTheState(String state) {
        assertThat(state).isEqualTo("charging");
        JsonNode bike = fleet.bikeAsOperator(fleet.bike());
        assertThat(bike.get("batteryPct").asInt()).isGreaterThan(startBattery);
        assertThat(bike.get("charging").asBoolean()).isTrue();
        assertThat(notChargingBikes()).doesNotContain(fleet.bike());
    }

    @Given("a docked bike with {int}% of battery, not available for reservation")
    public void aDockedBikeNotAvailableForReservation(int battery) {
        dockedBike(battery, Duration.ofMinutes(10));
        assertThat(availableAtTheDock()).isZero();
    }

    @When("telemetry reports its battery at {int}%")
    public void telemetryReportsItsBatteryAt(int battery) {
        fleet.report(fleet.bike(), battery, true, terminal, fleet.now());
    }

    @Then("the bike is available for reservation")
    public void theBikeIsAvailableForReservation() {
        assertThat(availableAtTheDock()).isEqualTo(1);
    }

    @Given("a docked bike whose battery has not increased for {int} minutes while below 100%")
    public void aDockedBikeWhoseBatteryHasNotIncreased(int minutes) {
        assertThat(charging.notChargingAfter()).isEqualTo(Duration.ofMinutes(minutes));
        dockedBike(50, Duration.ofMinutes(minutes));
        fleet.report(fleet.bike(), 50, true, terminal, fleet.now().minus(Duration.ofMinutes(minutes / 2)));
        fleet.report(fleet.bike(), 50, true, terminal, fleet.now());
    }

    @Then("the dock is flagged to the operator as {string}")
    public void theDockIsFlaggedToTheOperatorAs(String flag) {
        assertThat(flag).isEqualTo("not charging");
        assertThat(notChargingBikes()).contains(fleet.bike());
        JsonNode dock = api.json().valueStream()
            .filter(d -> d.get("bikeId").asString().equals(fleet.bike()))
            .findFirst().orElseThrow();
        assertThat(dock.get("terminalId").asString()).isEqualTo(fleet.terminal(terminal));
        assertThat(dock.get("batteryPct").asInt()).isEqualTo(50);
    }

    /** An active bike that docked {@code ago} at the terminal, reporting this battery. */
    private void dockedBike(int battery, Duration ago) {
        startBattery = battery;
        String bike = fleet.registerBike(terminal, "E_BIKE", "SHORT");
        fleet.activate(bike);
        Instant at = fleet.now().minus(ago);
        fleet.report(bike, battery, true, terminal, at);
    }

    private long availableAtTheDock() {
        api.token(fleet.myToken());
        api.send("GET", "/api/terminals", null);
        assertThat(api.status()).isEqualTo(200);
        return fleet.listedTerminal(terminal).get("availableBikes").asLong();
    }

    private List<String> notChargingBikes() {
        api.token(fleet.operatorToken());
        api.send("GET", "/api/operator/not-charging-docks", null);
        assertThat(api.status()).isEqualTo(200);
        List<String> bikes = new ArrayList<>();
        api.json().forEach(d -> bikes.add(d.get("bikeId").asString()));
        return bikes;
    }
}
