package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-84: the client manager reads and changes the rules of use through the REST API. The rule overrides
 * live in a table shared by the whole run, so each scenario starts and ends with none.
 */
public class PolicySteps {

    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");
    private static final LocalTime SCENARIO_TIME = LocalTime.of(10, 0);
    private static final LocalDate SCENARIO_DATE = LocalDate.of(2026, 11, 20);

    /** The labels of the Gherkin examples to the rule keys of the API. */
    private static final Map<String, String> RULE_KEYS = Map.of(
        "maximum short reservation", "max-short-reservation",
        "deposit", "deposit",
        "overtime fine per block", "overtime-fine-per-block",
        "terminal allowed capacity", "terminal-allowed-capacity");

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;
    private final AppUserRepository users;
    private final JwtTokenProvider tokens;
    private final JdbcTemplate jdbc;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    private AppUser manager;
    private String managerToken;
    private String firstRiderToken;
    private String firstReservationEnd;
    private String firstReservationId;
    private String activePlanToken;

    public PolicySteps(ApiSession api, FleetFixture fleet, MutableClock clock, AppUserRepository users,
                       JwtTokenProvider tokens, JdbcTemplate jdbc) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
        this.users = users;
        this.tokens = tokens;
        this.jdbc = jdbc;
    }

    @Before("@SCRUM-84")
    public void startScenario() {
        clock.set(SCENARIO_DATE.atTime(SCENARIO_TIME).atZone(CAMPUS).toInstant());
        jdbc.update("DELETE FROM rule_overrides");
        jdbc.update("DELETE FROM rule_changes");
        // Registration creates only END_USER, so the client manager is seeded; every assertion goes through the API.
        manager = users.save(new AppUser(UUID.randomUUID().toString(), "policy." + suffix.toLowerCase() + "@uvs.example",
            "hash", "Policy Manager " + suffix, Role.CLIENT_MANAGER));
        managerToken = tokens.generateToken(manager.getEmail(), Role.CLIENT_MANAGER);
        api.token(managerToken);
    }

    @After("@SCRUM-84")
    public void endScenario() {
        jdbc.update("DELETE FROM rule_overrides");
        jdbc.update("DELETE FROM rule_changes");
        clock.reset();
    }

    // ---- Maximum short reservation

    @When("I reserve a 100-minute period")
    public void iReserveA100MinutePeriod() {
        firstRiderToken = fleet.myToken();
        api.token(firstRiderToken);
        Instant start = startOfThePeriod();
        Instant end = start.plus(Duration.ofMinutes(100));
        firstReservationEnd = end.toString();
        api.send("POST", "/api/reservations", Map.of("bikeId", fleet.availableBike("Library"),
            "start", start.toString(), "end", end.toString()));
        assertThat(api.status()).as("reservation confirmed before the change").isEqualTo(201);
        firstReservationId = api.json().get("id").asString();
    }

    @When("I set the maximum short reservation to {int} minutes")
    public void iSetTheMaximumShortReservationTo(int minutes) {
        setRule("max-short-reservation", Integer.toString(minutes));
    }

    @Then("a new 100-minute reservation is rejected")
    public void aNew100MinuteReservationIsRejected() {
        api.token(fleet.tokenFor(fleet.newEndUser(), Role.END_USER));
        Instant start = startOfThePeriod();
        api.send("POST", "/api/reservations", Map.of("bikeId", fleet.availableBike("Library"),
            "start", start.toString(), "end", start.plus(Duration.ofMinutes(100)).toString()));
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.json().get("detail").asString()).isEqualTo("maximum duration exceeded");
    }

    @Then("the earlier reservation still ends when it was confirmed")
    public void theEarlierReservationStillEndsWhenItWasConfirmed() {
        api.token(firstRiderToken);
        api.send("GET", "/api/reservations", null);
        JsonNode confirmed = null;
        for (JsonNode reservation : api.json()) {
            if (reservation.get("id").asString().equals(firstReservationId)) {
                confirmed = reservation;
            }
        }
        assertThat(confirmed).as("the reservation confirmed before the change").isNotNull();
        assertThat(Instant.parse(confirmed.get("end").asString())).isEqualTo(Instant.parse(firstReservationEnd));
    }

    // ---- Bike types per user group

    @When("I allow {string} only for the group {string}")
    public void iAllowOnlyForTheGroup(String bikeType, String group) {
        setRule(groupKeyOf(bikeType), group);
    }

    @Then("a student does not see cargo bikes and cannot reserve or ride one")
    public void aStudentDoesNotSeeCargoBikesAndCannotReserveOrRideOne() {
        String cargoBike = fleet.availableBike("Library", "CARGO_BIKE");
        AppUser student = fleet.newUser(Role.END_USER, "Policy Student " + suffix);
        api.token(fleet.tokenFor(student.getEmail(), Role.END_USER));

        api.send("GET", "/api/terminals", null);
        JsonNode terminal = fleet.listedTerminal("Library");
        assertThat(terminal).as("the terminal in the student's list").isNotNull();
        assertThat(terminal.get("availableByType").get("CARGO_BIKE").asLong()).isZero();

        Instant start = startOfThePeriod();
        api.send("POST", "/api/reservations", Map.of("bikeId", cargoBike, "start", start.toString(),
            "end", start.plus(Duration.ofMinutes(30)).toString()));
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.json().get("detail").asString()).isEqualTo("bike type not allowed for your group");

        api.send("POST", "/api/rides", Map.of("bikeId", cargoBike));
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.json().get("detail").asString()).isEqualTo("bike type not allowed for your group");
    }

    // ---- Plan prices and semester dates

    @Given("a user has a SEMESTER plan at the current price")
    public void aUserHasASemesterPlanAtTheCurrentPrice() {
        activePlanToken = fleet.tokenFor(fleet.newEndUser(), Role.END_USER);
        clearWaitingList();
        fleet.freePlanBike("E_BIKE");
        subscribe(activePlanToken);
        assertThat(api.status()).isEqualTo(201);
        assertThat(api.json().get("plan").get("price").decimalValue()).isEqualByComparingTo("60.00");
    }

    @Given("the semester ends on {isoDate}")
    public void theSemesterEndsOn(LocalDate end) {
        setRule("semester-end", end.toString());
    }

    @When("I set the {string} plan to {string} EUR and the semester end to {isoDate}")
    public void iSetThePlanToAndTheSemesterEndTo(String plan, String price, LocalDate end) {
        setRule("plan-price-" + plan.toLowerCase(), price);
        setRule("semester-end", end.toString());
    }

    @Then("new plans use the new price and end date")
    public void newPlansUseTheNewPriceAndEndDate() {
        clearWaitingList();
        fleet.freePlanBike("E_BIKE");
        subscribe(fleet.tokenFor(fleet.newEndUser(), Role.END_USER));
        assertThat(api.status()).isEqualTo(201);
        JsonNode plan = api.json().get("plan");
        assertThat(plan.get("price").decimalValue()).isEqualByComparingTo("55.00");
        assertThat(LocalDate.parse(plan.get("endDate").asString())).isEqualTo(LocalDate.of(2027, 2, 5));
    }

    @Then("active plans keep the price they paid")
    public void activePlansKeepThePriceTheyPaid() {
        api.token(activePlanToken);
        api.send("GET", "/api/plans", null);
        assertThat(api.json().get(0).get("price").decimalValue()).isEqualByComparingTo("60.00");
    }

    // ---- Invalid values

    @When("I set the {string} to {string}")
    public void iSetTheTo(String label, String value) {
        String key = RULE_KEYS.get(label);
        assertThat(key).as("rule %s is known", label).isNotNull();
        api.token(managerToken);
        api.send("PATCH", "/api/rules/" + key, Map.of("value", value));
    }

    @Then("the change is rejected with a validation error")
    public void theChangeIsRejectedWithAValidationError() {
        assertThat(api.status()).isEqualTo(400);
        assertThat(api.contentType()).startsWith("application/problem+json");
        assertThat(api.json().get("detail").asString()).isNotBlank();
    }

    // ---- Audit

    @When("I change any rule")
    public void iChangeAnyRule() {
        setRule("max-short-reservation", "90");
    }

    @Then("the old value, the new value, my name and the time are recorded")
    public void theOldValueTheNewValueMyNameAndTheTimeAreRecorded() {
        api.token(managerToken);
        api.send("GET", "/api/rules/history", null);
        assertThat(api.status()).isEqualTo(200);
        JsonNode change = null;
        for (JsonNode entry : api.json()) {
            if (entry.get("rule").asString().equals("max-short-reservation")
                && entry.get("changedBy").asString().equals(manager.getFullName())) {
                change = entry;
                break;
            }
        }
        assertThat(change).as("the audit entry of the change").isNotNull();
        assertThat(change.get("oldValue").asString()).isEqualTo("120");
        assertThat(change.get("newValue").asString()).isEqualTo("90");
        assertThat(change.get("changedBy").asString()).isEqualTo(manager.getFullName());
        assertThat(Instant.parse(change.get("changedAt").asString())).isEqualTo(clock.instant());
    }

    // ---- helpers

    private void subscribe(String token) {
        api.token(token);
        // A plan needs a card: it waits for its payment (SCRUM-52, BR-14).
        api.send("PUT", "/api/me/payment-card", Map.of("cardToken", "tok_visa"));
        assertThat(api.status()).as("card registered").isEqualTo(204);
        api.send("POST", "/api/plans", Map.of("planType", "SEMESTER", "bikeType", "E_BIKE"));
    }

    /** The database is shared; a request another scenario left waiting would send this newcomer to the list (BR-17). */
    private void clearWaitingList() {
        jdbc.update("UPDATE waiting_list_requests SET status = 'EXPIRED', offered_bike_id = NULL, "
            + "offer_expires_at = NULL WHERE bike_type = 'E_BIKE' AND status IN ('WAITING', 'OFFERED')");
    }

    private Instant startOfThePeriod() {
        return clock.instant().plus(Duration.ofHours(2)).truncatedTo(ChronoUnit.MINUTES);
    }

    private void setRule(String key, String value) {
        api.token(managerToken);
        api.send("PATCH", "/api/rules/" + key, Map.of("value", value));
        assertThat(api.status()).as("rule %s set to %s", key, value).isEqualTo(200);
    }

    private static String groupKeyOf(String bikeType) {
        return bikeType.toLowerCase().replace('_', '-') + "-groups";
    }
}
