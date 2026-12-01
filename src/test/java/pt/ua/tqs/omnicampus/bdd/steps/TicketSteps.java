package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import io.cucumber.java.After;
import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import pt.ua.tqs.omnicampus.maintenance.application.SlaRules;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;

/** Steps of SCRUM-76. Dates and times are in the campus time zone. */
public class TicketSteps {

    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;
    private final SlaRules sla;

    public TicketSteps(ApiSession api, FleetFixture fleet, MutableClock clock, SlaRules sla) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
        this.sla = sla;
    }

    @ParameterType("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}")
    public LocalDateTime dateTime(String value) {
        return LocalDateTime.parse(value, DATE_TIME);
    }

    @After("@SCRUM-76")
    public void resetTheClock() {
        clock.reset();
    }

    @Given("the SLA is {int} hours for {string} and {int} hours for {string} tickets")
    public void theSlaIs(int firstHours, String first, int secondHours, String second) {
        assertThat(sla.of(TicketSeverity.valueOf(first))).isEqualTo(Duration.ofHours(firstHours));
        assertThat(sla.of(TicketSeverity.valueOf(second))).isEqualTo(Duration.ofHours(secondHours));
    }

    @When("I open a {string} ticket at {dateTime}")
    public void iOpenATicketAt(String severity, LocalDateTime at) {
        clock.set(at.atZone(CAMPUS).toInstant());
        fleet.registerBike("Workshop", "E_BIKE", "SHORT");
        open(severity);
        assertThat(api.status()).isEqualTo(201);
    }

    @Then("the ticket deadline is {dateTime}")
    public void theTicketDeadlineIs(LocalDateTime deadline) {
        assertThat(Instant.parse(api.json().get("deadline").asString()).atZone(CAMPUS).toLocalDateTime())
            .isEqualTo(deadline);
        assertThat(api.json().get("status").asString()).isEqualTo("OPEN");
    }

    @When("I open a ticket for it")
    public void iOpenATicketForIt() {
        open("NORMAL");
        assertThat(api.status()).isEqualTo(201);
    }

    @Then("the bike moves to {string} as soon as the ride ends")
    public void theBikeMovesToAsSoonAsTheRideEnds(String state) {
        assertThat(fleet.bikeAsOperator(fleet.bike()).get("state").asString()).isEqualTo("IN_USE");
        fleet.endMyRide("Workshop");
        assertThat(fleet.bikeAsOperator(fleet.bike()).get("state").asString()).isEqualTo(state);
    }

    private void open(String severity) {
        api.token(fleet.operatorToken());
        api.send("POST", "/api/tickets", Map.of("bikeId", fleet.bike(), "severity", severity,
            "description", "reported in the scenario"));
    }
}
