package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.service.AvailabilityRules;
import tools.jackson.databind.JsonNode;

/** Steps of SCRUM-50: each scenario has one bike, alone at its terminal, so the terminal's count is that bike. */
public class BatterySteps {

    private static final String TERMINAL = "Battery";

    private final ApiSession api;
    private final FleetFixture fleet;
    private final AvailabilityRules availability;

    public BatterySteps(ApiSession api, FleetFixture fleet, AvailabilityRules availability) {
        this.api = api;
        this.fleet = fleet;
        this.availability = availability;
    }

    @Given("the reservation threshold is {int}% of battery")
    public void theReservationThresholdIs(int threshold) {
        assertThat(availability.batteryThreshold()).isEqualTo(threshold);
    }

    @Given("an otherwise available e-bike reporting {int}% of battery")
    public void anOtherwiseAvailableEBikeReporting(int battery) {
        String bike = fleet.availableBike(TERMINAL);
        fleet.report(bike, battery, false, TERMINAL, fleet.now());
    }

    @Given("a bike was listed as available")
    public void aBikeWasListedAsAvailable() {
        fleet.availableBike(TERMINAL);
        searchAsEndUser();
        theBikeIsListed();
    }

    @Given("telemetry then reports its battery at {int}%")
    public void telemetryThenReportsItsBatteryAt(int battery) {
        fleet.report(fleet.bike(), battery, false, TERMINAL, fleet.now());
    }

    @Given("a bike has sent no telemetry for more than {int} minutes")
    public void aBikeHasSentNoTelemetryForMoreThan(int minutes) {
        assertThat(availability.telemetryMaxAge()).isEqualTo(Duration.ofMinutes(minutes));
        String bike = fleet.registerBike(TERMINAL, "E_BIKE", "SHORT");
        fleet.activate(bike);
        // Its only reading is one second older than the maximum age.
        fleet.report(bike, FleetFixture.CHARGED, false, TERMINAL,
            fleet.now().minus(Duration.ofMinutes(minutes)).minusSeconds(1));
    }

    @When("I reserve it")
    public void iReserveIt() {
        Instant start = fleet.now().truncatedTo(ChronoUnit.MINUTES).plus(Duration.ofMinutes(10));
        api.token(fleet.myToken());
        api.send("POST", "/api/reservations", Map.of("bikeId", fleet.bike(), "start", start.toString(),
            "end", start.plus(Duration.ofHours(1)).toString()));
    }

    @Then("the bike is listed")
    public void theBikeIsListed() {
        assertThat(availableAtTerminal()).isEqualTo(1);
    }

    @Then("the bike is not listed")
    public void theBikeIsNotListed() {
        assertThat(availableAtTerminal()).isZero();
    }

    private void searchAsEndUser() {
        api.token(fleet.tokenFor(fleet.me(), Role.END_USER));
        api.send("GET", "/api/terminals", null);
        assertThat(api.status()).isEqualTo(200);
    }

    private long availableAtTerminal() {
        JsonNode terminal = fleet.listedTerminal(TERMINAL);
        assertThat(terminal).as("terminal listed").isNotNull();
        assertThat(terminal.get("freeDocks").asInt()).as("one bike docked").isEqualTo(terminal.get("docks").asInt() - 1);
        return terminal.get("availableBikes").asLong();
    }
}
