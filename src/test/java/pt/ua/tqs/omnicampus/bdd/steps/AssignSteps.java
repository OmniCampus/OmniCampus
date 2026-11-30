package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;

/** Steps of SCRUM-77: the operator assigns tickets; technicians read their work list. */
public class AssignSteps {

    private final ApiSession api;
    private final FleetFixture fleet;
    private String ticketId;
    private AppUser technician;

    public AssignSteps(ApiSession api, FleetFixture fleet) {
        this.api = api;
        this.fleet = fleet;
    }

    @Given("an open ticket with no assignee")
    public void anOpenTicketWithNoAssignee() {
        fleet.registerBike("Workshop", "E_BIKE", "SHORT");
        api.token(fleet.operatorToken());
        api.send("POST", "/api/tickets", Map.of("bikeId", fleet.bike(), "severity", "HIGH"));
        assertThat(api.status()).isEqualTo(201);
        ticketId = api.json().get("id").asString();
        assertThat(api.json().get("assignedTechnicianId").isNull()).isTrue();
    }

    @When("I assign it to the technician {string}")
    public void iAssignItToTheTechnician(String name) {
        technician = fleet.newUser(Role.TECHNICIAN, name);
        assign(technician.getId());
    }

    @Then("the ticket status is {string}")
    public void theTicketStatusIs(String status) {
        assertThat(api.status()).isEqualTo(200);
        assertThat(api.json().get("status").asString()).isEqualTo(status);
        assertThat(api.json().get("assignedTechnicianId").asString()).isEqualTo(technician.getId());
    }

    @Then("it appears in that technician's work list")
    public void itAppearsInThatTechniciansWorkList() {
        api.token(fleet.tokenFor(technician.getEmail(), Role.TECHNICIAN));
        api.send("GET", "/api/tickets/work-list", null);
        assertThat(api.status()).isEqualTo(200);
        assertThat(api.json().valueStream().map(t -> t.get("id").asString())).contains(ticketId);
    }

    @When("I assign a ticket to a user without the role {string}")
    public void iAssignATicketToAUserWithoutTheRole(String role) {
        anOpenTicketWithNoAssignee();
        AppUser notATechnician = fleet.newUser(Role.END_USER, "Not A Technician");
        assertThat(notATechnician.getRole().name()).isNotEqualTo(role);
        api.expectRejection("assignee must be a technician");
        api.afterRejection(() -> {
            api.token(fleet.operatorToken());
            api.send("GET", "/api/tickets/" + ticketId, null);
            assertThat(api.json().get("status").asString()).isEqualTo("OPEN");
        });
        assign(notATechnician.getId());
    }

    private void assign(String userId) {
        api.token(fleet.operatorToken());
        api.send("PATCH", "/api/tickets/" + ticketId + "/assignee", Map.of("technicianId", userId));
    }
}
