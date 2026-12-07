package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import pt.ua.tqs.omnicampus.payments.application.FineRules;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-57. A short ride is due at the end of its reserved period when it starts from a reservation, and after
 * the maximum duration of a short reservation otherwise (BR-06); the business clock is then moved to that due time plus
 * the overtime.
 */
public class OvertimeFineSteps {

    private final ApiSession api;
    private final FleetFixture fleet;
    private final Fines fines;
    private final MutableClock clock;
    private final FineRules rules;

    private String rideId;

    public OvertimeFineSteps(ApiSession api, FleetFixture fleet, Fines fines, MutableClock clock, FineRules rules) {
        this.api = api;
        this.fleet = fleet;
        this.fines = fines;
        this.clock = clock;
        this.rules = rules;
    }

    @Given("the overtime fine is {bigdecimal} EUR per started {int} minutes, capped at {bigdecimal} EUR")
    public void theOvertimeFineIs(BigDecimal perBlock, int blockMinutes, BigDecimal cap) {
        assertThat(rules.overtimePerBlock()).isEqualByComparingTo(perBlock);
        assertThat(rules.overtimeBlock()).isEqualTo(Duration.ofMinutes(blockMinutes));
        assertThat(rules.overtimeCap()).isEqualByComparingTo(cap);
    }

    @When("a ride ends with {int} minutes of overtime")
    public void aRideEndsWithMinutesOfOvertime(int minutes) {
        endRideAfter(Duration.ofMinutes(minutes));
    }

    @When("a ride ends within the allowed time")
    public void aRideEndsWithinTheAllowedTime() {
        endRideAfter(Duration.ofMinutes(-10));
    }

    @When("a ride from a reservation ends {int} minutes after the reserved period")
    public void aRideFromAReservationEndsAfterTheReservedPeriod(int minutes) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MINUTES);
        Instant start = now.plus(Duration.ofMinutes(2));
        Instant end = start.plus(Duration.ofMinutes(30));
        clock.set(now.plus(Duration.ofMinutes(1)));
        String bike = fleet.availableBike("Library");
        api.token(fleet.myToken());
        api.send("POST", "/api/reservations", Map.of("bikeId", bike, "start", start.toString(),
            "end", end.toString()));
        assertThat(api.status()).as("reserved").isEqualTo(201);
        clock.set(start);
        rideId = fleet.startMyRide();
        assertThat(Instant.parse(api.json().get("dueAt").asString())).as("due at the end of the period")
            .isEqualTo(end);
        clock.set(end.plus(Duration.ofMinutes(minutes)));
        JsonNode ride = fleet.endMyRide("Engineering");
        assertThat(ride.get("overtimeMinutes").asInt()).isEqualTo(minutes);
    }

    @Then("the user is fined {bigdecimal} EUR")
    public void theUserIsFinedEur(BigDecimal amount) {
        fines.assertOvertimeFine(rideId, amount);
    }

    @Then("no fine is created")
    public void noFineIsCreated() {
        fines.assertNoFine();
    }

    /** Starts an immediate ride and ends it {@code late} after it was due (early if negative). */
    private void endRideAfter(Duration late) {
        clock.set(clock.instant().truncatedTo(ChronoUnit.MINUTES));
        fleet.availableBike("Library");
        rideId = fleet.startMyRide();
        Instant due = Instant.parse(api.json().get("dueAt").asString());
        clock.set(due.plus(late));
        JsonNode ride = fleet.endMyRide("Engineering");
        assertThat(ride.get("overtimeMinutes").asInt()).isEqualTo((int) Math.max(0, late.toMinutes()));
    }
}
