package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import pt.ua.tqs.omnicampus.service.ReservationRules;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-47. The ride is started through the API with the business clock set, and the clock is then moved to
 * the time the ride ends; times of day are in the campus time zone.
 */
public class RideEndSteps {

    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");
    private static final LocalTime RIDE_START = LocalTime.of(10, 0);

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;
    private final ReservationRules rules;
    private String rideId;
    private JsonNode ended;

    public RideEndSteps(ApiSession api, FleetFixture fleet, MutableClock clock, ReservationRules rules) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
        this.rules = rules;
    }

    /** After every scenario: other features, such as SCRUM-44, reuse these steps and their clock. */
    @After
    public void resetTheClock() {
        clock.reset();
    }

    @Given("I have a ride in progress that started {int} minutes ago")
    public void iHaveARideInProgressThatStarted(int minutes) {
        startRideAt(today(RIDE_START));
        clock.set(today(RIDE_START).plus(Duration.ofMinutes(minutes)));
    }

    @Given("my ride had to end at {hourMinute}")
    public void myRideHadToEndAt(LocalTime due) {
        // An immediate use is due after the maximum duration of a short reservation (BR-06).
        startRideAt(today(due).minus(rules.maxDuration()));
        assertThat(Instant.parse(api.json().get("dueAt").asString())).isEqualTo(today(due));
    }

    @When("I end the ride at the terminal {string}")
    public void iEndTheRideAtTheTerminal(String terminal) {
        if (rideId == null) {
            startRideAt(clock.instant());
        }
        api.expectRejection("terminal is full");
        endAt(terminal);
    }

    @When("I end it at {hourMinute} at a terminal with a free dock")
    public void iEndItAtATerminalWithAFreeDock(LocalTime time) {
        clock.set(today(time));
        fleet.terminal("Engineering", 12);
        endAt("Engineering");
    }

    @Then("the ride is closed with a duration of {int} minutes and no overtime")
    public void theRideIsClosedWithADurationAndNoOvertime(int minutes) {
        assertClosed();
        assertThat(ended.get("durationMinutes").asInt()).isEqualTo(minutes);
        assertThat(ended.get("overtimeMinutes").asInt()).isZero();
    }

    @Then("the ride is closed with {int} minutes of overtime")
    public void theRideIsClosedWithMinutesOfOvertime(int minutes) {
        assertClosed();
        assertThat(ended.get("overtimeMinutes").asInt()).isEqualTo(minutes);
    }

    @Then("the bike is docked at {string}")
    public void theBikeIsDockedAt(String terminal) {
        JsonNode bike = fleet.bikeAsOperator(fleet.bike());
        assertThat(bike.get("terminalId").asString()).isEqualTo(fleet.terminal(terminal));
        assertThat(bike.get("state").asString()).isEqualTo("AVAILABLE");
    }

    @Then("I am shown the nearest terminals with free docks")
    public void iAmShownTheNearestTerminalsWithFreeDocks() {
        JsonNode nearest = ended.get("nearestTerminals");
        assertThat(nearest).as("nearest terminals").isNotNull();
        assertThat(nearest.size()).isPositive();
        List<Long> distances = new ArrayList<>();
        nearest.forEach(t -> {
            assertThat(t.get("freeDocks").asInt()).isPositive();
            assertThat(t.get("id").asString()).isNotEqualTo(fleet.terminal("Engineering"));
            distances.add(t.get("distanceMeters").asLong());
        });
        assertThat(distances).isSorted();
        api.token(fleet.myToken());
        api.send("GET", "/api/rides", null);
        assertThat(api.json().get(0).get("status").asString()).isEqualTo("IN_PROGRESS");
    }

    @Then("an overtime fine is created \\(US-17)")
    public void anOvertimeFineIsCreated() {
        api.token(fleet.myToken());
        api.send("GET", "/api/fines", null);
        assertThat(api.status()).isEqualTo(200);
        JsonNode fine = api.json().get(0);
        assertThat(fine).as("a fine").isNotNull();
        assertThat(fine.get("type").asString()).isEqualTo("OVERTIME");
        assertThat(fine.get("rideId").asString()).isEqualTo(rideId);
        assertThat(fine.get("status").asString()).isEqualTo("UNPAID");
        // 30 minutes are two started blocks of 15 minutes at 0.50 EUR (BR-19).
        assertThat(fine.get("amount").decimalValue()).isEqualByComparingTo(new BigDecimal("1.00"));
    }

    private void startRideAt(Instant start) {
        clock.set(start);
        String bike = fleet.availableBike("Library");
        api.token(fleet.myToken());
        api.send("POST", "/api/rides", Map.of("bikeId", bike));
        assertThat(api.status()).as("ride started").isEqualTo(201);
        rideId = api.json().get("id").asString();
    }

    private void endAt(String terminal) {
        api.token(fleet.myToken());
        api.send("PATCH", "/api/rides/" + rideId, Map.of("terminalId", fleet.terminal(terminal)));
        ended = api.json();
    }

    private void assertClosed() {
        assertThat(api.status()).isEqualTo(200);
        assertThat(ended.get("status").asString()).isEqualTo("ENDED");
    }

    private Instant today(LocalTime time) {
        return LocalDate.ofInstant(clock.instant(), CAMPUS).atTime(time).atZone(CAMPUS).toInstant();
    }
}
