package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import pt.ua.tqs.omnicampus.payments.application.FineRules;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-57. Each ride is an immediate use, due after the longest short reservation (BR-06); the business
 * clock is moved to its end, the given minutes after it was due.
 */
public class OvertimeFineSteps {

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;
    private final FineRules rules;

    private String rideId;

    public OvertimeFineSteps(ApiSession api, FleetFixture fleet, MutableClock clock, FineRules rules) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
        this.rules = rules;
    }

    @After("@SCRUM-57")
    public void resetTheClock() {
        clock.reset();
    }

    @Given("the overtime fine is {bigdecimal} EUR per started {int} minutes, capped at {bigdecimal} EUR")
    public void theOvertimeFineIs(BigDecimal perBlock, int blockMinutes, BigDecimal cap) {
        assertThat(rules.overtimePerBlock()).isEqualByComparingTo(perBlock);
        assertThat(rules.overtimeBlock()).isEqualTo(Duration.ofMinutes(blockMinutes));
        assertThat(rules.overtimeCap()).isEqualByComparingTo(cap);
    }

    @When("a ride ends with {int} minutes of overtime")
    public void aRideEndsWithMinutesOfOvertime(int minutes) {
        endRide(Duration.ofMinutes(minutes));
    }

    @When("a ride ends within the allowed time")
    public void aRideEndsWithinTheAllowedTime() {
        endRide(Duration.ofMinutes(-10));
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
        JsonNode fines = myFines();
        if (amount.signum() == 0) {
            assertThat(fines.size()).as("no fine for a ride without overtime").isZero();
            return;
        }
        assertThat(fines.size()).isEqualTo(1);
        JsonNode fine = fines.get(0);
        assertThat(fine.get("type").asString()).isEqualTo("OVERTIME");
        assertThat(fine.get("amount").decimalValue()).isEqualByComparingTo(amount);
        assertThat(fine.get("rideId").asString()).isEqualTo(rideId);
        assertThat(fine.get("status").asString()).isEqualTo("UNPAID");
    }

    @Then("no fine is created")
    public void noFineIsCreated() {
        assertThat(myFines().size()).isZero();
    }

    /** Starts an immediate ride and ends it {@code late} after it was due (early if negative). */
    private void endRide(Duration late) {
        clock.set(Instant.now().truncatedTo(ChronoUnit.MINUTES));
        fleet.availableBike("Library");
        rideId = fleet.startMyRide();
        Instant due = Instant.parse(api.json().get("dueAt").asString());
        clock.set(due.plus(late));
        JsonNode ride = fleet.endMyRide("Engineering");
        assertThat(ride.get("overtimeMinutes").asInt()).isEqualTo(Math.max(0, late.toMinutes()));
    }

    private JsonNode myFines() {
        api.token(fleet.myToken());
        api.send("GET", "/api/fines", null);
        assertThat(api.status()).isEqualTo(200);
        return api.json();
    }
}
