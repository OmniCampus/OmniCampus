package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.After;
import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import pt.ua.tqs.omnicampus.plans.application.PlanRules;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import tools.jackson.databind.JsonNode;

/** Steps of SCRUM-51 (and the waiting list of SCRUM-54). Dates are campus days. */
public class PlanSteps {

    private static final String DOCK = "Plans";

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;
    private final PlanRules rules;
    private final JdbcTemplate jdbc;
    private JsonNode subscription;

    public PlanSteps(ApiSession api, FleetFixture fleet, MutableClock clock, PlanRules rules, JdbcTemplate jdbc) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
        this.rules = rules;
        this.jdbc = jdbc;
    }

    @ParameterType("\\d{4}-\\d{2}-\\d{2}")
    public LocalDate isoDate(String value) {
        return LocalDate.parse(value);
    }

    @After("@SCRUM-51")
    public void resetTheClock() {
        clock.reset();
    }

    @Given("the current semester ends on {isoDate} and the academic year on {isoDate}")
    public void theCurrentSemesterEndsOn(LocalDate semesterEnd, LocalDate yearEnd) {
        assertThat(rules.semesterEnds()).contains(semesterEnd);
        assertThat(rules.academicYearEnds()).contains(yearEnd);
    }

    @Given("a plan bike of type {string} is free")
    public void aPlanBikeOfTypeIsFree(String type) {
        fleet.activate(fleet.registerBike(DOCK, type, "PLAN"));
    }

    @When("I subscribe to the {string} plan starting on {isoDate}")
    public void iSubscribeToThePlanStartingOn(String plan, LocalDate start) {
        clock.set(start.atTime(LocalTime.of(10, 0)).atZone(rules.timeZone()).toInstant());
        subscribe(plan, "E_BIKE");
    }

    @Then("my plan is active until the end of {isoDate}")
    public void myPlanIsActiveUntilTheEndOf(LocalDate end) {
        assertThat(api.status()).isEqualTo(201);
        assertThat(subscription.get("outcome").asString()).isEqualTo("ACTIVE");
        assertThat(subscription.get("plan").get("status").asString()).isEqualTo("ACTIVE");
        assertThat(LocalDate.parse(subscription.get("plan").get("endDate").asString())).isEqualTo(end);
    }

    @Given("I have an active plan with the bike {string}")
    public void iHaveAnActivePlanWithTheBike(String frame) {
        noFreePlanBike("E_BIKE");
        String bike = fleet.registerBike(DOCK, "E_BIKE", "PLAN", frame + "-" + fleet.suffix());
        fleet.activate(bike);
        subscribe(PlanType.MONTH.name(), "E_BIKE");
        assertThat(subscription.get("plan").get("bikeId").asString()).isEqualTo(bike);
    }

    @When("the bike is docked at a terminal")
    public void theBikeIsDockedAtATerminal() {
        fleet.report(fleet.bike(), FleetFixture.CHARGED, true, "Library", fleet.now());
        JsonNode bike = fleet.bikeAsOperator(fleet.bike());
        assertThat(bike.get("terminalId").asString()).isEqualTo(fleet.terminal("Library"));
    }

    @Then("it is not available to other users")
    public void itIsNotAvailableToOtherUsers() {
        String other = fleet.tokenFor(fleet.newEndUser(), Role.END_USER);
        Instant start = fleet.now().truncatedTo(ChronoUnit.MINUTES).plus(Duration.ofMinutes(10));
        api.token(other);
        api.send("POST", "/api/reservations", Map.of("bikeId", fleet.bike(), "start", start.toString(),
            "end", start.plus(Duration.ofHours(1)).toString()));
        assertThat(api.status()).isEqualTo(409);
        api.send("POST", "/api/rides", Map.of("bikeId", fleet.bike()));
        assertThat(api.status()).isEqualTo(409);
        api.send("GET", "/api/terminals", null);
        assertThat(fleet.listedTerminal("Library").get("availableBikes").asInt()).isZero();
    }

    @Then("I can start a ride on it without a reservation")
    public void iCanStartARideOnItWithoutAReservation() {
        fleet.startMyRide();
        assertThat(api.json().get("planId").asString()).isEqualTo(subscription.get("plan").get("id").asString());
        assertThat(api.json().get("reservationId").isNull()).isTrue();
        assertThat(fleet.bikeAsOperator(fleet.bike()).get("state").asString()).isEqualTo("IN_USE");
    }

    @Given("I have an active plan")
    public void iHaveAnActivePlan() {
        aPlanBikeOfTypeIsFree("E_BIKE");
        subscribe(PlanType.SEMESTER.name(), "E_BIKE");
        assertThat(subscription.get("outcome").asString()).isEqualTo("ACTIVE");
    }

    @When("I subscribe to another plan")
    public void iSubscribeToAnotherPlan() {
        aPlanBikeOfTypeIsFree("E_BIKE");
        subscribe(PlanType.YEAR.name(), "E_BIKE");
    }

    @Then("the subscription is rejected")
    public void theSubscriptionIsRejected() {
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.contentType()).startsWith("application/problem+json");
        assertThat(api.json().get("detail").asString()).isEqualTo("user already has an active plan or waiting request");
    }

    @Given("no plan bike of type {string} is free")
    public void noPlanBikeOfTypeIsFree(String type) {
        noFreePlanBike(type);
    }

    @When("I subscribe to a plan for an {string}")
    public void iSubscribeToAPlanForAn(String type) {
        subscribe(PlanType.SEMESTER.name(), type);
    }

    @Then("I am placed in the waiting list \\(US-14)")
    public void iAmPlacedInTheWaitingList() {
        assertThat(api.status()).isEqualTo(201);
        assertThat(subscription.get("outcome").asString()).isEqualTo("WAITING");
        assertThat(subscription.get("waitingRequest").get("status").asString()).isEqualTo("WAITING");
    }

    private void subscribe(String plan, String bikeType) {
        api.token(fleet.myToken());
        api.send("POST", "/api/plans", Map.of("planType", plan, "bikeType", bikeType));
        subscription = api.json();
    }

    /**
     * Makes every free plan bike of the type busy, as the scenario needs. The database is shared by the whole run, so
     * other scenarios and tests may have left free plan bikes behind; none of them needs one later.
     */
    private void noFreePlanBike(String type) {
        jdbc.update("UPDATE bikes SET state = 'MAINTENANCE' WHERE bike_usage = 'PLAN' AND type = ? AND state = 'AVAILABLE'",
            type);
    }
}
