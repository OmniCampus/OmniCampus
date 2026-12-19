package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import tools.jackson.databind.JsonNode;

/** Steps of SCRUM-68: the end user's dashboard, GET /api/me/activity, after acting through the API. */
public class DashboardSteps {

    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;

    private JsonNode dashboard;
    private String myRide;

    public DashboardSteps(ApiSession api, FleetFixture fleet, MutableClock clock) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
    }

    // The clock is reset after every scenario by CommonSteps.

    @Given("I have a ride in progress that is due in {int} minutes")
    public void iHaveARideInProgressThatIsDueIn(int minutes) {
        rideInProgressDueAtNowPlus(Duration.ofMinutes(minutes));
    }

    @Given("I have a ride in progress that was due {int} minutes ago")
    public void iHaveARideInProgressThatWasDue(int minutes) {
        rideInProgressDueAtNowPlus(Duration.ofMinutes(-minutes));
    }

    /** Starts my ride, then moves the clock so that it is due {@code untilDue} from now (negative: already overdue). */
    private void rideInProgressDueAtNowPlus(Duration untilDue) {
        clock.set(clock.instant().truncatedTo(ChronoUnit.MINUTES));
        fleet.availableBike("Library");
        fleet.startMyRide();
        Instant due = Instant.parse(api.json().get("dueAt").asString());
        clock.set(due.minus(untilDue));
    }

    @Given("I am in the waiting list for a {string}")
    public void iAmInTheWaitingListForA(String bikeType) {
        fleet.noFreePlanBike(bikeType);
        api.token(fleet.myToken());
        api.send("POST", "/api/plans", Map.of("planType", "MONTH", "bikeType", bikeType));
        assertThat(api.status()).isEqualTo(201);
        assertThat(api.json().get("outcome").asString()).isEqualTo("WAITING");
    }

    @Given("I ended a ride {int} minutes late at {string}")
    public void iEndedARideMinutesLateAt(int minutes, String terminal) {
        myRide = rideEndedLate(fleet.myToken(), minutes, terminal);
    }

    @Given("another user ended a ride {int} minutes late at {string}")
    public void anotherUserEndedARideMinutesLateAt(int minutes, String terminal) {
        rideEndedLate(fleet.tokenFor(fleet.newEndUser(), Role.END_USER), minutes, terminal);
    }

    @Given("another user has an active plan")
    public void anotherUserHasAnActivePlan() {
        String token = fleet.tokenFor(fleet.newEndUser(), Role.END_USER);
        fleet.activate(fleet.registerBike("Plans", "E_BIKE", "PLAN"));
        api.token(token);
        // A plan is paid before it is ACTIVE (SCRUM-52, BR-14).
        api.send("PUT", "/api/me/payment-card", Map.of("cardToken", "tok_visa"));
        assertThat(api.status()).as("another user's card").isEqualTo(204);
        api.send("POST", "/api/plans", Map.of("planType", "MONTH", "bikeType", "E_BIKE"));
        assertThat(api.status()).as("another user's plan").isEqualTo(201);
        String plan = api.json().get("plan").get("id").asString();
        api.send("POST", "/api/plans/" + plan + "/payment", null);
        assertThat(api.status()).as("another user's plan paid").isEqualTo(200);
    }

    @Given("another user has a confirmed reservation that starts at {hourMinute}")
    public void anotherUserHasAConfirmedReservationThatStartsAt(LocalTime start) {
        clock.set(today(start.minusHours(1)));
        String token = fleet.tokenFor(fleet.newEndUser(), Role.END_USER);
        String bike = fleet.availableBike("Library");
        Instant from = today(start);
        api.token(token);
        api.send("POST", "/api/reservations", Map.of("bikeId", bike, "start", from.toString(),
            "end", from.plus(Duration.ofMinutes(90)).toString()));
        assertThat(api.status()).as("another user's reservation").isEqualTo(201);
        assertThat(api.json().get("status").asString()).isEqualTo("CONFIRMED");
    }

    @When("I open my dashboard")
    public void iOpenMyDashboard() {
        api.token(fleet.myToken());
        api.send("GET", "/api/me/activity", null);
        assertThat(api.status()).isEqualTo(200);
        dashboard = api.json();
    }

    @Then("it shows my ride with {int} minutes left before overtime")
    public void itShowsMyRideWithMinutesLeftBeforeOvertime(int minutes) {
        JsonNode current = dashboard.get("current");
        assertThat(current.get("kind").asString()).isEqualTo("RIDE");
        assertThat(current.get("bikeId").asString()).isEqualTo(fleet.bike());
        assertThat(current.get("minutesLeft").asLong()).isEqualTo(minutes);
    }

    @Then("it shows my ride as {int} minutes overdue")
    public void itShowsMyRideAsMinutesOverdue(int minutes) {
        JsonNode current = dashboard.get("current");
        assertThat(current.get("kind").asString()).isEqualTo("RIDE");
        assertThat(current.get("minutesLeft").asLong()).isEqualTo(-minutes);
    }

    @Then("it shows my reservation from {hourMinute} to {hourMinute} with {int} minutes left")
    public void itShowsMyReservationFromToWithMinutesLeft(LocalTime start, LocalTime end, int minutes) {
        JsonNode current = dashboard.get("current");
        assertThat(current.get("kind").asString()).isEqualTo("RESERVATION");
        assertThat(Instant.parse(current.get("start").asString())).isEqualTo(today(start));
        assertThat(Instant.parse(current.get("end").asString())).isEqualTo(today(end));
        assertThat(current.get("minutesLeft").asLong()).isEqualTo(minutes);
    }

    @Then("it shows my plan with its end date")
    public void itShowsMyPlanWithItsEndDate() {
        JsonNode plan = dashboard.get("plan");
        assertThat(plan.get("status").asString()).isEqualTo("ACTIVE");
        assertThat(LocalDate.parse(plan.get("endDate").asString()))
            .isAfterOrEqualTo(LocalDate.ofInstant(clock.instant(), CAMPUS));
        assertThat(dashboard.get("waitingRequest").isNull()).isTrue();
    }

    @Then("it shows my waiting-list request with its position")
    public void itShowsMyWaitingListRequestWithItsPosition() {
        JsonNode request = dashboard.get("waitingRequest");
        assertThat(request.get("status").asString()).isEqualTo("WAITING");
        assertThat(request.get("position").asLong()).isPositive();
        assertThat(dashboard.get("plan").isNull()).isTrue();
    }

    @Then("my past ride shows its date, its terminals, its duration and a fine of {bigdecimal} EUR")
    public void myPastRideShows(BigDecimal fine) {
        JsonNode ride = dashboard.get("pastRides").get(0);
        assertThat(ride.get("id").asString()).isEqualTo(myRide);
        assertThat(ride.get("startedAt").asString()).isNotBlank();
        assertThat(ride.get("fromTerminal").asString()).startsWith("Library");
        assertThat(ride.get("toTerminal").asString()).startsWith("Engineering");
        assertThat(ride.get("durationMinutes").asLong()).isPositive();
        assertThat(ride.get("fine").decimalValue()).isEqualByComparingTo(fine);
    }

    @Then("my fines show {bigdecimal} EUR for {string} with the status {string}")
    public void myFinesShow(BigDecimal amount, String reason, String status) {
        JsonNode movement = dashboard.get("money").get(0);
        assertThat(movement.get("kind").asString()).isEqualTo("FINE");
        assertThat(movement.get("amount").decimalValue()).isEqualByComparingTo(amount);
        assertThat(movement.get("reason").asString()).isEqualTo(reason);
        assertThat(movement.get("status").asString()).isEqualTo(status);
    }

    @Then("my money shows a {string} of {bigdecimal} EUR for {string} with the status {string}")
    public void myMoneyShows(String kind, BigDecimal amount, String reason, String status) {
        List<JsonNode> movements = new ArrayList<>();
        dashboard.get("money").forEach(movements::add);
        assertThat(movements).filteredOn(m -> kind.equals(m.get("kind").asString())).singleElement().satisfies(m -> {
            assertThat(m.get("amount").decimalValue()).isEqualByComparingTo(amount);
            assertThat(m.get("reason").asString()).isEqualTo(reason);
            assertThat(m.get("status").asString()).isEqualTo(status);
        });
    }

    @Then("I see only my own ride, plan and reservation")
    public void iSeeOnlyMyOwnRidePlanAndReservation() {
        List<String> rides = new ArrayList<>();
        dashboard.get("pastRides").forEach(r -> rides.add(r.get("id").asString()));
        assertThat(rides).containsExactly(myRide);
        assertThat(dashboard.get("money").size()).isZero();
        assertThat(dashboard.get("plan").isNull()).as("another user's plan").isTrue();
        assertThat(dashboard.get("current").isNull()).as("another user's reservation").isTrue();
    }

    /** An immediate ride from the Library, ended at the terminal {@code minutes} after it was due; returns its id. */
    private String rideEndedLate(String token, int minutes, String terminal) {
        clock.set(clock.instant().truncatedTo(ChronoUnit.MINUTES));
        String bike = fleet.availableBike("Library");
        api.token(token);
        api.send("POST", "/api/rides", Map.of("bikeId", bike));
        assertThat(api.status()).isEqualTo(201);
        String ride = api.json().get("id").asString();
        clock.set(Instant.parse(api.json().get("dueAt").asString()).plus(Duration.ofMinutes(minutes)));
        api.send("PATCH", "/api/rides/" + ride, Map.of("terminalId", fleet.terminal(terminal)));
        assertThat(api.status()).isEqualTo(200);
        return ride;
    }

    private Instant today(LocalTime time) {
        return LocalDate.ofInstant(clock.instant(), CAMPUS).atTime(time).atZone(CAMPUS).toInstant();
    }
}
