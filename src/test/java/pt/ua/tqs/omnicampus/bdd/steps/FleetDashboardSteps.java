package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-73. Bikes, telemetry and tickets come from the operator's API and the telemetry port; the operator
 * reads the dashboard through the API.
 */
public class FleetDashboardSteps {

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;

    private JsonNode before;
    private JsonNode dashboard;
    private Instant readAt;
    private final List<String> bikes = new ArrayList<>();
    private final List<String> tickets = new ArrayList<>();

    public FleetDashboardSteps(ApiSession api, FleetFixture fleet, MutableClock clock) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
    }

    @After("@SCRUM-73")
    public void resetTheClock() {
        clock.reset();
    }

    // ---- reading

    @Given("the fleet dashboard was read")
    public void theFleetDashboardWasRead() {
        iReadTheFleetDashboard();
        before = dashboard;
    }

    @When("I read the fleet dashboard")
    public void iReadTheFleetDashboard() {
        api.token(fleet.operatorToken());
        readAt = fleet.now();
        api.send("GET", "/api/operator/fleet-dashboard", null);
        assertThat(api.status()).isEqualTo(200);
        dashboard = api.json();
    }

    // ---- states

    @Given("the terminal {string} with {int} docks holds an available short-use bike, a short-use bike in maintenance "
        + "and a plan bike in maintenance")
    public void theTerminalHoldsBikes(String terminal, int docks) {
        fleet.terminal(terminal, docks);
        fleet.availableBike(terminal);
        fleet.registerBike(terminal, "E_BIKE", "SHORT");
        fleet.registerBike(terminal, "E_BIKE", "PLAN");
    }

    @Then("{string} holds {int} {string} bike {string}, {int} {string} bike {string} and {int} {string} bike {string}")
    public void theTerminalHolds(String terminal, int first, String usage1, String state1, int second, String usage2,
                                 String state2, int third, String usage3, String state3) {
        JsonNode states = terminal(terminal).get("bikes");
        assertThat(states).hasSize(3);
        assertThat(count(states, usage1, state1)).isEqualTo(first);
        assertThat(count(states, usage2, state2)).isEqualTo(second);
        assertThat(count(states, usage3, state3)).isEqualTo(third);
    }

    @Then("the fleet has {int} more {string} bike {string}, {int} more {string} bike {string} and {int} more {string} "
        + "bike {string}")
    public void theFleetHasMore(int first, String usage1, String state1, int second, String usage2, String state2,
                                int third, String usage3, String state3) {
        assertThat(added(usage1, state1)).isEqualTo(first);
        assertThat(added(usage2, state2)).isEqualTo(second);
        assertThat(added(usage3, state3)).isEqualTo(third);
    }

    // ---- occupancy and charging

    @Given("the terminal {string} with {int} docks holds two bikes reporting {int} % of battery")
    public void theTerminalHoldsTwoBikes(String terminal, int docks, int battery) {
        fleet.terminal(terminal, docks);
        for (int i = 0; i < 2; i++) {
            String bike = fleet.registerBike(terminal, "E_BIKE", "SHORT");
            fleet.report(bike, battery, true, terminal, fleet.now());
            bikes.add(bike);
        }
    }

    @Given("{int} minutes later only the second one has charged")
    public void minutesLaterOnlyTheSecondHasCharged(int minutes) {
        clock.set(fleet.now().plus(Duration.ofMinutes(minutes)));
        fleet.report(bikes.get(1), 70, true, "Chargers", fleet.now());
    }

    @Then("{string} is {bigdecimal} % occupied with {int} dock not charging")
    public void isOccupiedWithDocksNotCharging(String terminal, BigDecimal occupancy, int notCharging) {
        JsonNode status = terminal(terminal);
        assertThat(status.get("docked").asInt()).isEqualTo(2);
        assertThat(status.get("occupancyPercent").decimalValue()).isEqualByComparingTo(occupancy);
        assertThat(status.get("notChargingDocks").asInt()).isEqualTo(notCharging);
    }

    // ---- battery and telemetry

    @Given("a short-use bike at {string} reported {int} % of battery just now")
    public void aBikeReportedJustNow(String terminal, int battery) {
        aBikeReported(terminal, battery, fleet.now());
    }

    @Given("a short-use bike at {string} reported {int} % of battery {int} minutes ago")
    public void aBikeReportedMinutesAgo(String terminal, int battery, int minutes) {
        aBikeReported(terminal, battery, fleet.now().minus(Duration.ofMinutes(minutes)));
    }

    @When("that bike reports {int} % of battery")
    public void thatBikeReports(int battery) {
        fleet.report(bikes.getLast(), battery, false, "Live", fleet.now());
    }

    @Then("only the first bike is listed below the reservation threshold of {int} %")
    public void onlyTheFirstBikeIsBelowTheThreshold(int threshold) {
        assertThat(dashboard.get("batteryThreshold").asInt()).isEqualTo(threshold);
        assertThat(mine(dashboard.get("belowReservationThreshold"))).containsExactly(bikes.getFirst());
    }

    @Then("only the second bike is listed with no telemetry for more than 5 minutes")
    public void onlyTheSecondBikeIsStale() {
        assertThat(mine(dashboard.get("staleTelemetry"))).containsExactly(bikes.get(1));
    }

    @Then("the bike is listed below the reservation threshold")
    public void theBikeIsListedBelowTheThreshold() {
        assertThat(mine(before.get("belowReservationThreshold"))).isEmpty();
        assertThat(mine(dashboard.get("belowReservationThreshold"))).containsExactly(bikes.getLast());
    }

    @Then("the dashboard was generated at most {int} seconds ago")
    public void theDashboardWasGeneratedAtMostSecondsAgo(int seconds) {
        Instant generated = Instant.parse(dashboard.get("generatedAt").asString());
        assertThat(Duration.between(generated, readAt).abs()).isLessThanOrEqualTo(Duration.ofSeconds(seconds));
    }

    // ---- tickets and plans

    @Given("a NORMAL ticket is opened for a bike at {string}")
    public void aNormalTicketIsOpened(String terminal) {
        open(terminal, "NORMAL");
    }

    @Given("an hour later a HIGH ticket is opened for another bike at {string}")
    public void anHourLaterAHighTicketIsOpened(String terminal) {
        clock.set(fleet.now().plus(Duration.ofHours(1)));
        open(terminal, "HIGH");
    }

    @Then("the HIGH ticket comes before the NORMAL ticket, by SLA deadline")
    public void theHighTicketComesFirst() {
        List<String> listed = new ArrayList<>();
        Instant previous = Instant.MIN;
        for (JsonNode ticket : dashboard.get("openTickets")) {
            Instant deadline = Instant.parse(ticket.get("deadline").asString());
            assertThat(deadline).isAfterOrEqualTo(previous);
            previous = deadline;
            if (tickets.contains(ticket.get("id").asString())) {
                listed.add(ticket.get("severity").asString());
            }
        }
        assertThat(listed).containsExactly("HIGH", "NORMAL");
    }

    @Then("the plan of that bike is listed as not returned")
    public void thePlanOfThatBikeIsListedAsNotReturned() {
        List<String> frames = new ArrayList<>();
        dashboard.get("notReturnedPlans").forEach(plan -> frames.add(plan.get("frameNumber").asString()));
        assertThat(frames).contains(fleet.frameNumberOf(fleet.bike()));
    }

    // ---- helpers

    private void aBikeReported(String terminal, int battery, Instant at) {
        String bike = fleet.registerBike(terminal, "E_BIKE", "SHORT");
        fleet.report(bike, battery, false, terminal, at);
        bikes.add(bike);
    }

    private void open(String terminal, String severity) {
        String bike = fleet.registerBike(terminal, "E_BIKE", "SHORT");
        api.token(fleet.operatorToken());
        api.send("POST", "/api/tickets", Map.of("bikeId", bike, "severity", severity));
        assertThat(api.status()).isEqualTo(201);
        tickets.add(api.json().get("id").asString());
    }

    private JsonNode terminal(String name) {
        String id = fleet.terminal(name);
        for (JsonNode terminal : dashboard.get("terminals")) {
            if (terminal.get("id").asString().equals(id)) {
                return terminal;
            }
        }
        throw new AssertionError("terminal " + name + " not on the dashboard");
    }

    private List<String> mine(JsonNode flagged) {
        List<String> ids = new ArrayList<>();
        flagged.forEach(bike -> {
            if (bikes.contains(bike.get("id").asString())) {
                ids.add(bike.get("id").asString());
            }
        });
        return ids;
    }

    private static long count(JsonNode states, String usage, String state) {
        for (JsonNode entry : states) {
            if (entry.get("usage").asString().equals(usage) && entry.get("state").asString().equals(state)) {
                return entry.get("bikes").asLong();
            }
        }
        return 0;
    }

    private long added(String usage, String state) {
        return count(dashboard.get("fleet"), usage, state) - count(before.get("fleet"), usage, state);
    }
}
