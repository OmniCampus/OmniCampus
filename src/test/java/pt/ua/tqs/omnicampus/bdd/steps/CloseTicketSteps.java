package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-78. "I" am a technician; the operator opens and assigns the tickets. The business clock is set so
 * that the time to repair is known: tickets are opened at the scenario's start and closed three hours later.
 */
public class CloseTicketSteps {

    private static final Duration REPAIR = Duration.ofHours(3);

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;

    private AppUser me;
    private String ticketId;
    private String bikeId;
    private Instant openedAt;
    private final List<String> myTickets = new ArrayList<>();

    public CloseTicketSteps(ApiSession api, FleetFixture fleet, MutableClock clock) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
    }

    @After("@SCRUM-78")
    public void resetTheClock() {
        clock.reset();
    }

    /** Three tickets opened an hour apart, so their deadlines (BR-29) are not in the order they were opened. */
    @Given("I have {int} assigned tickets")
    public void iHaveAssignedTickets(int count) {
        Instant start = Instant.now().truncatedTo(ChronoUnit.MINUTES);
        String[] severities = {"NORMAL", "HIGH", "NORMAL"};
        for (int i = 0; i < count; i++) {
            clock.set(start.plus(Duration.ofHours(i)));
            myTickets.add(assignedTicket(technician(), severities[i % severities.length]));
        }
    }

    @When("I open my work list")
    public void iOpenMyWorkList() {
        api.token(fleet.tokenFor(me.getEmail(), Role.TECHNICIAN));
        api.send("GET", "/api/tickets/work-list", null);
        assertThat(api.status()).isEqualTo(200);
    }

    @Then("the tickets are ordered by SLA deadline, the nearest first")
    public void theTicketsAreOrderedBySlaDeadline() {
        List<String> ids = new ArrayList<>();
        List<Instant> deadlines = new ArrayList<>();
        api.json().forEach(t -> {
            ids.add(t.get("id").asString());
            deadlines.add(Instant.parse(t.get("deadline").asString()));
        });
        assertThat(ids).containsExactlyInAnyOrderElementsOf(myTickets);
        assertThat(deadlines).isSorted();
        // The HIGH ticket, opened second, is due first.
        assertThat(ids.getFirst()).isEqualTo(myTickets.get(1));
    }

    @Given("a ticket assigned to me and another open ticket on the same bike")
    public void aTicketAssignedToMeAndAnotherOpenTicket() {
        aTicketAssignedToMe();
        openTicket(bikeId, fleet.newUser(Role.TECHNICIAN, "Other Technician"), "NORMAL");
    }

    @Given("a ticket assigned to me")
    public void aTicketAssignedToMe() {
        clock.set(Instant.now().truncatedTo(ChronoUnit.MINUTES));
        ticketId = assignedTicket(technician(), "HIGH");
    }

    @When("I close it with the resolution {string}")
    public void iCloseItWithTheResolution(String resolution) {
        clock.set(openedAt.plus(REPAIR));
        close(me, ticketId, resolution);
    }

    @Then("the ticket is {string} and the time to repair is recorded")
    public void theTicketIsAndTheTimeToRepairIsRecorded(String status) {
        assertThat(api.status()).isEqualTo(200);
        JsonNode ticket = api.json();
        assertThat(ticket.get("status").asString()).isEqualTo(status);
        assertThat(Instant.parse(ticket.get("closedAt").asString())).isEqualTo(openedAt.plus(REPAIR));
        assertThat(ticket.get("timeToRepairMinutes").asLong()).isEqualTo(REPAIR.toMinutes());
    }

    @Then("the bike is {string} if it has no other open ticket")
    public void theBikeIsIfItHasNoOtherOpenTicket(String state) {
        // The bike of this scenario had this ticket only.
        assertBikeState(state);
    }

    @Then("the bike is {string} with another ticket still open")
    public void theBikeIsWithAnotherTicketStillOpen(String state) {
        assertBikeState(state);
    }

    private void assertBikeState(String state) {
        assertThat(fleet.bikeAsOperator(bikeId).get("state").asString()).isEqualTo(state);
    }

    @When("I try to close a ticket assigned to another technician")
    public void iTryToCloseATicketAssignedToAnotherTechnician() {
        technician();
        AppUser other = fleet.newUser(Role.TECHNICIAN, "Other Technician");
        String theirs = assignedTicket(other, "NORMAL");
        api.expectRejection(403, "only the assigned technician can close the ticket");
        api.afterRejection(() -> {
            api.token(fleet.operatorToken());
            api.send("GET", "/api/tickets/" + theirs, null);
            assertThat(api.json().get("status").asString()).isEqualTo("ASSIGNED");
        });
        close(me, theirs, "not mine to close");
    }

    private AppUser technician() {
        if (me == null) {
            me = fleet.newUser(Role.TECHNICIAN, "Bruno Matias");
        }
        return me;
    }

    /** The operator opens a ticket for a new bike and assigns it to the technician; returns the ticket id. */
    private String assignedTicket(AppUser technician, String severity) {
        bikeId = fleet.registerBike("Workshop", "E_BIKE", "SHORT");
        return openTicket(bikeId, technician, severity);
    }

    /** The operator opens a ticket for the bike and assigns it to the technician; returns the ticket id. */
    private String openTicket(String bike, AppUser technician, String severity) {
        api.token(fleet.operatorToken());
        api.send("POST", "/api/tickets", Map.of("bikeId", bike, "severity", severity));
        assertThat(api.status()).isEqualTo(201);
        String id = api.json().get("id").asString();
        openedAt = Instant.parse(api.json().get("openedAt").asString());
        api.send("PATCH", "/api/tickets/" + id + "/assignee", Map.of("technicianId", technician.getId()));
        assertThat(api.status()).isEqualTo(200);
        return id;
    }

    private void close(AppUser technician, String ticket, String resolution) {
        api.token(fleet.tokenFor(technician.getEmail(), Role.TECHNICIAN));
        api.send("PATCH", "/api/tickets/" + ticket + "/close", Map.of("resolution", resolution));
    }
}
