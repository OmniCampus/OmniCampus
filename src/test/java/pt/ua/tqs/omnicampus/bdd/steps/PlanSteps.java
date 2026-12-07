package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;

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

/** Steps of SCRUM-51. Dates are campus days. */
public class PlanSteps {

    private static final String DOCK = "Plans";

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;
    private final PlanRules rules;
    private JsonNode subscription;
    private int subscriptionStatus;

    public PlanSteps(ApiSession api, FleetFixture fleet, MutableClock clock, PlanRules rules) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
        this.rules = rules;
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
        assertThat(subscriptionStatus).isEqualTo(201);
        // The subscription holds the bike but waits for its payment (SCRUM-52, BR-14).
        assertThat(subscription.get("outcome").asString()).isEqualTo("PENDING_PAYMENT");
        JsonNode plan = myPlan();
        assertThat(plan.get("status").asString()).isEqualTo("ACTIVE");
        assertThat(LocalDate.parse(plan.get("endDate").asString())).isEqualTo(end);
    }

    @Given("I have an active plan with the bike {string}")
    public void iHaveAnActivePlanWithTheBike(String frame) {
        fleet.noFreePlanBike("E_BIKE");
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
        assertThat(myPlan().get("status").asString()).isEqualTo("ACTIVE");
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
        fleet.noFreePlanBike(type);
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
        // A plan is paid with the user's card: the simulated gateway authorises "tok_visa" (SCRUM-52, BR-14).
        api.send("PUT", "/api/me/payment-card", Map.of("cardToken", "tok_visa"));
        assertThat(api.status()).isEqualTo(204);
        api.send("POST", "/api/plans", Map.of("planType", plan, "bikeType", bikeType));
        subscription = api.json();
        subscriptionStatus = api.status();
        if (api.status() == 201 && "PENDING_PAYMENT".equals(subscription.path("outcome").asString())) {
            api.send("POST", "/api/plans/" + subscription.get("plan").get("id").asString() + "/payment", null);
            assertThat(api.status()).as("plan paid (SCRUM-52)").isEqualTo(200);
        }
    }

    /** The caller's latest plan, as the plan screen reads it. */
    private JsonNode myPlan() {
        api.token(fleet.myToken());
        api.send("GET", "/api/plans", null);
        assertThat(api.status()).isEqualTo(200);
        return api.json().get(0);
    }
}
