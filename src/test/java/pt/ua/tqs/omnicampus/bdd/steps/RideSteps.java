package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import pt.ua.tqs.omnicampus.service.ReservationRules;
import tools.jackson.databind.JsonNode;

/** Steps of SCRUM-46. Times of day are in the campus time zone; the business clock is set by the reserved-ride steps. */
public class RideSteps {

    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;
    private final ReservationRules rules;
    private Instant reservedEnd;
    private JsonNode ride;

    public RideSteps(ApiSession api, FleetFixture fleet, MutableClock clock, ReservationRules rules) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
        this.rules = rules;
    }

    @After("@SCRUM-46")
    public void resetTheClock() {
        clock.reset();
    }

    @Given("I have no active reservation or ride")
    public void iHaveNoActiveReservationOrRide() {
        api.token(fleet.myToken());
        api.send("GET", "/api/reservations", null);
        assertThat(api.json().valueStream().map(r -> r.get("status").asString())).doesNotContain("CONFIRMED");
        api.send("GET", "/api/rides", null);
        assertThat(api.json().valueStream().map(r -> r.get("status").asString())).doesNotContain("IN_PROGRESS");
    }

    @When("I start an immediate use of that bike")
    public void iStartAnImmediateUseOfThatBike() {
        startRide(fleet.myToken());
    }

    @Then("a ride starts now")
    public void aRideStartsNow() {
        assertThat(ride).as("ride started").isNotNull();
        Instant startedAt = Instant.parse(ride.get("startedAt").asString());
        assertThat(startedAt).isCloseTo(fleet.now(), within(5, ChronoUnit.SECONDS));
        assertThat(ride.get("status").asString()).isEqualTo("IN_PROGRESS");
        assertThat(ride.get("bikeId").asString()).isEqualTo(fleet.bike());
        // An immediate use may last as long as a short reservation (BR-06).
        assertThat(Instant.parse(ride.get("dueAt").asString())).isEqualTo(startedAt.plus(rules.maxDuration()));
    }

    @Given("I have a confirmed reservation that starts at {hourMinute}")
    public void iHaveAConfirmedReservationThatStartsAt(LocalTime start) {
        clock.set(today(start.minusHours(1)));
        String bike = fleet.availableBike("Library");
        reservedEnd = today(start.plusMinutes(90));
        reserve(fleet.myToken(), bike, today(start), reservedEnd);
        assertThat(api.status()).isEqualTo(201);
        assertThat(api.json().get("status").asString()).isEqualTo("CONFIRMED");
    }

    @When("I start the ride at {hourMinute}")
    public void iStartTheRideAt(LocalTime time) {
        clock.set(today(time));
        startRide(fleet.myToken());
    }

    @Then("the ride must end by the end of the reserved period")
    public void theRideMustEndByTheEndOfTheReservedPeriod() {
        assertThat(ride).as("ride started").isNotNull();
        assertThat(Instant.parse(ride.get("dueAt").asString())).isEqualTo(reservedEnd);
        assertThat(ride.get("reservationId").asString()).isNotBlank();
    }

    @Given("a bike is reserved by another user")
    public void aBikeIsReservedByAnotherUser() {
        String bike = fleet.availableBike("Library");
        Instant start = fleet.now().truncatedTo(ChronoUnit.MINUTES);
        reserve(fleet.tokenFor(fleet.newEndUser(), Role.END_USER), bike, start, start.plus(Duration.ofHours(1)));
        assertThat(api.status()).isEqualTo(201);
    }

    @When("I try to start a ride on it")
    public void iTryToStartARideOnIt() {
        api.expectRejection("bike is no longer available");
        api.afterRejection(() -> assertThat(fleet.bikeAsOperator(fleet.bike()).get("state").asString())
            .isEqualTo("RESERVED"));
        startRide(fleet.myToken());
    }

    @Then("the ride is rejected with the message {string}")
    public void theRideIsRejectedWithTheMessage(String message) {
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.contentType()).startsWith("application/problem+json");
        assertThat(api.json().get("detail").asString()).isEqualTo(message);
        assertThat(ride).as("no ride started").isNull();
    }

    private void startRide(String token) {
        api.token(token);
        api.send("POST", "/api/rides", Map.of("bikeId", fleet.bike()));
        ride = api.status() == 201 ? api.json() : null;
    }

    private void reserve(String token, String bike, Instant start, Instant end) {
        api.token(token);
        api.send("POST", "/api/reservations", Map.of("bikeId", bike, "start", start.toString(), "end", end.toString()));
    }

    private Instant today(LocalTime time) {
        return LocalDate.ofInstant(clock.instant(), CAMPUS).atTime(time).atZone(CAMPUS).toInstant();
    }
}
