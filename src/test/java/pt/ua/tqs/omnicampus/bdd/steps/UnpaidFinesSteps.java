package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-62: the operations a user with an unpaid fine cannot start (BR-23), the ride it never interrupts, and
 * the operations it lets through once the fines are paid. Times of day are in the campus time zone.
 */
public class UnpaidFinesSteps {

    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");
    private static final LocalTime SCENARIO_TIME = LocalTime.of(13, 0);

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;
    private final JdbcTemplate jdbc;
    private JsonNode ended;

    public UnpaidFinesSteps(ApiSession api, FleetFixture fleet, MutableClock clock, JdbcTemplate jdbc) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
        this.jdbc = jdbc;
    }

    /** The scenario runs with the business clock at 13:00 today, so its period is always ahead of it. */
    @Before("@SCRUM-62")
    public void setTheClock() {
        clock.set(LocalDate.now(CAMPUS).atTime(SCENARIO_TIME).atZone(CAMPUS).toInstant());
    }

    @After("@SCRUM-62")
    public void resetTheClock() {
        clock.reset();
    }

    @When("I reserve a bike")
    public void iReserveABike() {
        api.afterRejection(this::nothingWasCreated);
        reserve(fleet.availableBike("Library"), LocalTime.of(14, 0), LocalTime.of(15, 30));
    }

    @When("I start an immediate ride")
    public void iStartAnImmediateRide() {
        api.afterRejection(this::nothingWasCreated);
        fleet.availableBike("Library");
        api.token(fleet.myToken());
        api.send("POST", "/api/rides", Map.of("bikeId", fleet.bike()));
    }

    @When("I subscribe to a plan")
    public void iSubscribeToAPlan() {
        api.afterRejection(this::nothingWasCreated);
        // A free plan bike, so that only the fine can stand in the way.
        fleet.activate(fleet.registerBike("Plans", "E_BIKE", "PLAN"));
        askForAPlan();
    }

    @When("I join the waiting list")
    public void iJoinTheWaitingList() {
        api.afterRejection(this::nothingWasCreated);
        fleet.noFreePlanBike("E_BIKE");
        askForAPlan();
    }

    @Then("the operation is rejected with the message {string}")
    public void theOperationIsRejectedWithTheMessage(String message) {
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.contentType()).startsWith("application/problem+json");
        assertThat(api.json().get("detail").asString()).isEqualTo(message);
        api.rejectionChecks().forEach(Runnable::run);
    }

    @Given("I am riding")
    public void iAmRiding() {
        fleet.availableBike("Library");
        fleet.startMyRide();
    }

    /**
     * A fine of the scenario's user becomes unpaid while they ride, as when the client manager rejects its contest
     * (BR-24). Written directly: no endpoint creates a fine.
     */
    @Given("one of my fines becomes unpaid")
    public void oneOfMyFinesBecomesUnpaid() {
        jdbc.update("INSERT INTO fines (id, user_id, type, amount, reason, status, created_at)"
            + " VALUES (?, (SELECT id FROM app_users WHERE email = ?), 'OVERTIME', ?, 'overtime of 30 minutes',"
            + " 'UNPAID', now())", UUID.randomUUID().toString(), fleet.me(), new BigDecimal("1.00"));
    }

    @When("I end the ride at a terminal")
    public void iEndTheRideAtATerminal() {
        fleet.terminal("Engineering");
        ended = fleet.endMyRide("Engineering");
    }

    @Then("the ride ends normally")
    public void theRideEndsNormally() {
        assertThat(ended.get("status").asString()).isEqualTo("ENDED");
        assertThat(ended.get("endedAt").isNull()).isFalse();
        api.token(fleet.myToken());
        api.send("GET", "/api/fines", null);
        assertThat(api.json().valueStream().map(fine -> fine.get("status").asString())).containsExactly("UNPAID");
    }

    /** Each fine is paid with a registered card, as the dashboard does (SCRUM-61). */
    @Given("all my fines are paid")
    public void allMyFinesArePaid() {
        api.token(fleet.myToken());
        api.send("PUT", "/api/me/payment-card", Map.of("cardToken", "tok_visa"));
        assertThat(api.status()).as("card registered").isEqualTo(204);
        api.send("GET", "/api/fines", null);
        for (JsonNode fine : api.json()) {
            api.send("POST", "/api/fines/" + fine.get("id").asString() + "/payment", null);
            assertThat(api.status()).as("fine paid").isEqualTo(200);
        }
        api.send("GET", "/api/fines", null);
        assertThat(api.json().valueStream().map(fine -> fine.get("status").asString())).containsExactly("PAID");
    }

    private void askForAPlan() {
        api.token(fleet.myToken());
        api.send("POST", "/api/plans", Map.of("planType", "MONTH", "bikeType", "E_BIKE"));
    }

    private void reserve(String bike, LocalTime start, LocalTime end) {
        api.token(fleet.myToken());
        api.send("POST", "/api/reservations",
            Map.of("bikeId", bike, "start", today(start).toString(), "end", today(end).toString()));
    }

    private Instant today(LocalTime time) {
        return LocalDate.ofInstant(clock.instant(), CAMPUS).atTime(time).atZone(CAMPUS).toInstant();
    }

    /** The refused request started nothing: no reservation, ride, plan or waiting request of the user is open. */
    private void nothingWasCreated() {
        api.token(fleet.myToken());
        api.send("GET", "/api/reservations", null);
        assertThat(api.json().valueStream().map(r -> r.get("status").asString())).doesNotContain("CONFIRMED");
        api.send("GET", "/api/rides", null);
        assertThat(api.json().valueStream().map(r -> r.get("status").asString())).doesNotContain("IN_PROGRESS");
        api.send("GET", "/api/plans", null);
        assertThat(api.json().valueStream().map(plan -> plan.get("status").asString())).doesNotContain("ACTIVE");
        api.send("GET", "/api/waiting-list-requests", null);
        assertThat(api.json().valueStream().map(request -> request.get("status").asString()))
            .doesNotContain("WAITING");
    }
}
