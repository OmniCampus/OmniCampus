package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.integration.MutableClock;

/**
 * Steps of SCRUM-79. The operator opens the tickets and reads them through the API; the business clock is moved to
 * the times of each scenario (campus time zone). The {dateTime} parameter type is the one of TicketSteps.
 */
public class SlaFlagSteps {

    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;

    private String ticketId;
    private final List<String> ordered = new ArrayList<>();

    public SlaFlagSteps(ApiSession api, FleetFixture fleet, MutableClock clock) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
    }

    @Given("a {string} ticket opened at {dateTime}")
    public void aTicketOpenedAt(String severity, LocalDateTime at) {
        ticketId = openAt(severity, at.atZone(CAMPUS).toInstant());
    }

    @Given("the technician closes it at {dateTime}")
    public void theTechnicianClosesItAt(LocalDateTime at) {
        AppUser technician = fleet.newUser(Role.TECHNICIAN, "Bruno Matias");
        api.token(fleet.operatorToken());
        api.send("PATCH", "/api/tickets/" + ticketId + "/assignee", Map.of("technicianId", technician.getId()));
        assertThat(api.status()).isEqualTo(200);
        clock.set(at.atZone(CAMPUS).toInstant());
        api.token(fleet.tokenFor(technician.getEmail(), Role.TECHNICIAN));
        api.send("PATCH", "/api/tickets/" + ticketId + "/close", Map.of("resolution", "brakes adjusted"));
        assertThat(api.status()).isEqualTo(200);
    }

    @When("the operator reads it at {dateTime}")
    public void theOperatorReadsItAt(LocalDateTime at) {
        clock.set(at.atZone(CAMPUS).toInstant());
        api.token(fleet.operatorToken());
        api.send("GET", "/api/tickets/" + ticketId, null);
        assertThat(api.status()).isEqualTo(200);
    }

    @Then("the ticket is flagged {string}")
    public void theTicketIsFlagged(String flag) {
        assertThat(api.json().get("sla").asString()).isEqualTo(flag);
    }

    @Given("a NORMAL ticket, an at-risk HIGH ticket and a breached HIGH ticket")
    public void threeTickets() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);
        String breached = openAt("HIGH", now.minus(Duration.ofHours(9)));
        String atRisk = openAt("HIGH", now.minus(Duration.ofHours(7)));
        String onTrack = openAt("NORMAL", now.minus(Duration.ofHours(1)));
        clock.set(now);
        ordered.addAll(List.of(breached, atRisk, onTrack));
    }

    @When("the operator opens the ticket queue")
    public void theOperatorOpensTheTicketQueue() {
        api.token(fleet.operatorToken());
        api.send("GET", "/api/tickets/queue", null);
        assertThat(api.status()).isEqualTo(200);
    }

    @Then("the breached ticket comes first, then the at-risk one, then the one on track")
    public void theBreachedTicketComesFirst() {
        List<String> mine = new ArrayList<>();
        api.json().forEach(ticket -> {
            if (ordered.contains(ticket.get("id").asString())) {
                mine.add(ticket.get("id").asString());
            }
        });
        assertThat(mine).containsExactlyElementsOf(ordered);
    }

    /** The operator opens a ticket for a new bike at {@code at}; returns its id. */
    private String openAt(String severity, Instant at) {
        clock.set(at);
        fleet.registerBike("Workshop", "E_BIKE", "SHORT");
        api.token(fleet.operatorToken());
        api.send("POST", "/api/tickets", Map.of("bikeId", fleet.bike(), "severity", severity));
        assertThat(api.status()).isEqualTo(201);
        return api.json().get("id").asString();
    }
}
