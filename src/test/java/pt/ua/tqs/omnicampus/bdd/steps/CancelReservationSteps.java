package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

import io.cucumber.java.After;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-48. The reservation comes from the SCRUM-46 step "I have a confirmed reservation that starts at";
 * the no-show check runs on its own schedule (every half second in the acceptance tests), so its scenario waits for
 * the reservation to show as NO_SHOW through the API.
 */
public class CancelReservationSteps {

    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");
    private static final Duration NO_SHOW_WAIT = Duration.ofSeconds(10);

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;

    public CancelReservationSteps(ApiSession api, FleetFixture fleet, MutableClock clock) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
    }

    @After("@SCRUM-48")
    public void resetTheClock() {
        clock.reset();
    }

    @When("I cancel it at {hourMinute}")
    public void iCancelItAt(LocalTime time) {
        String reservation = myReservation().get("id").asString();
        clock.set(today(time));
        api.token(fleet.myToken());
        api.send("POST", "/api/reservations/" + reservation + "/cancel", null);
    }

    @When("it is {hourMinute} and I have not started the ride")
    public void itIsAndIHaveNotStartedTheRide(LocalTime time) throws InterruptedException {
        clock.set(today(time));
        Instant deadline = Instant.now().plus(NO_SHOW_WAIT);
        while (!"NO_SHOW".equals(myReservation().get("status").asString()) && Instant.now().isBefore(deadline)) {
            Thread.sleep(200);
        }
    }

    @Then("my reservation is {string} in my history")
    public void myReservationIsInMyHistory(String status) {
        assertThat(myReservation().get("status").asString()).isEqualTo(status);
    }

    @Then("the cancellation is rejected with the message {string}")
    public void theCancellationIsRejectedWithTheMessage(String message) {
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.contentType()).startsWith("application/problem+json");
        assertThat(api.json().get("detail").asString()).isEqualTo(message);
    }

    /** The scenario's user has a single reservation: the one of the Given step. */
    private JsonNode myReservation() {
        api.token(fleet.myToken());
        api.send("GET", "/api/reservations", null);
        assertThat(api.status()).isEqualTo(200);
        assertThat(api.json().size()).as("reservations of the scenario's user").isEqualTo(1);
        return api.json().get(0);
    }

    private Instant today(LocalTime time) {
        return LocalDate.ofInstant(clock.instant(), CAMPUS).atTime(time).atZone(CAMPUS).toInstant();
    }
}
