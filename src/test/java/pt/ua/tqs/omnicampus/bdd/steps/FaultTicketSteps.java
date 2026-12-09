package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import tools.jackson.databind.JsonNode;

/** Steps of SCRUM-82: a fault reported by telemetry opens a maintenance ticket (BR-29). */
public class FaultTicketSteps {

    private static final String DEPOT = "Depot";

    private final ApiSession api;
    private final FleetFixture fleet;

    public FaultTicketSteps(ApiSession api, FleetFixture fleet) {
        this.api = api;
        this.fleet = fleet;
    }

    @Given("a bike in service")
    public void aBikeInService() {
        fleet.availableBike(DEPOT);
        assertThat(fleet.bikeAsOperator(fleet.bike()).get("state").asString()).isEqualTo("AVAILABLE");
    }

    @When("telemetry reports the fault {string}")
    public void telemetryReportsTheFault(String code) {
        fleet.reportFault(fleet.bike(), code);
    }

    @When("telemetry reports the fault {string} twice")
    public void telemetryReportsTheFaultTwice(String code) {
        fleet.reportFault(fleet.bike(), code);
        fleet.reportFault(fleet.bike(), code);
    }

    @Then("an open {string} ticket has the fault code {string}")
    public void anOpenTicketHasTheFaultCode(String severity, String code) {
        JsonNode open = openTicket();
        assertThat(open.get("severity").asString()).isEqualTo(severity);
        assertThat(open.get("faultCode").asString()).isEqualTo(code);
    }

    @Then("the bike has {int} ticket")
    public void theBikeHasTickets(int count) {
        assertThat(tickets().size()).isEqualTo(count);
    }

    private JsonNode openTicket() {
        JsonNode open = null;
        for (JsonNode ticket : tickets()) {
            if (!"CLOSED".equals(ticket.get("status").asString())) {
                assertThat(open).as("one open ticket").isNull();
                open = ticket;
            }
        }
        assertThat(open).as("an open ticket").isNotNull();
        return open;
    }

    private JsonNode tickets() {
        api.token(fleet.operatorToken());
        api.send("GET", "/api/tickets?bikeId=" + fleet.bike(), null);
        assertThat(api.status()).isEqualTo(200);
        return api.json();
    }
}
