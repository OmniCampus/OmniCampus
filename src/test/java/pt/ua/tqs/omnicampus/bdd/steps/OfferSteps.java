package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import pt.ua.tqs.omnicampus.plans.application.PlanRules;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-56: the offer of a plan bike is valid for 48 hours, and the applicant accepts or declines it
 * (BR-14, BR-18). Time comes from the controllable clock, never from sleeping. Paying the plan is US-12 (SCRUM-52):
 * accepting holds the plan and paying it activates it.
 */
public class OfferSteps {

    private static final String DOCK = "Plans";
    private static final String TYPE = "E_BIKE";
    private static final String PASSWORD = "securepassword123";
    /** The applicant asking behind me, so that "the next applicant receives the offer" has someone to receive it. */
    private static final String OTHER_STUDENT = "STUDENT";
    private static final String STAFF = "STAFF";

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;
    private final JdbcTemplate jdbc;
    private final PlanRules rules;

    private final List<String> emails = new ArrayList<>();
    private String myToken;
    private String nextToken;
    private String bike;
    private String offerId;

    public OfferSteps(ApiSession api, FleetFixture fleet, MutableClock clock, JdbcTemplate jdbc, PlanRules rules) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
        this.jdbc = jdbc;
        this.rules = rules;
    }

    @After("@SCRUM-56 or @SCRUM-86")
    public void leaveNoOpenRequest() {
        endOpenRequests();
        clock.reset();
    }

    @Given("I am first in the waiting list")
    public void iAmFirstInTheWaitingList() {
        endOpenRequests();
        fleet.noFreePlanBike(TYPE);
        myToken = applicant(OTHER_STUDENT);
        askForPlan(myToken);
        nextToken = applicant(STAFF);
        askForPlan(nextToken);
    }

    @When("a plan bike of the type I asked for becomes free")
    public void aPlanBikeOfTheTypeIAskedForBecomesFree() {
        bike = fleet.registerBike(DOCK, TYPE, "PLAN");
        fleet.activate(bike);
    }

    @Then("I receive an offer valid for 48 hours")
    public void iReceiveAnOfferValidFor48Hours() {
        JsonNode request = myRequest(myToken);
        assertThat(request.get("status").asString()).isEqualTo("OFFERED");
        assertThat(request.get("offeredBikeId").asString()).isEqualTo(bike);
        // The offer was made moments before this check and the deadline is stored to the microsecond.
        Instant expiresAt = Instant.parse(request.get("offerExpiresAt").asString());
        assertThat(Duration.between(expiresAt, clock.instant().plus(rules.offerValidity())).abs())
            .isLessThan(Duration.ofSeconds(5));
        assertThat(Duration.between(expiresAt, clock.instant().plus(Duration.ofHours(48))).abs())
            .isLessThan(Duration.ofSeconds(5));
        offerId = request.get("id").asString();
    }

    @Given("I have a valid offer")
    public void iHaveAValidOffer() {
        iAmFirstInTheWaitingList();
        aPlanBikeOfTheTypeIAskedForBecomesFree();
        iReceiveAnOfferValidFor48Hours();
    }

    @When("I accept it and pay the plan")
    public void iAcceptItAndPayThePlan() {
        api.token(myToken);
        api.send("PUT", "/api/me/payment-card", Map.of("cardToken", "tok_visa"));
        assertThat(api.status()).as("card registered").isEqualTo(204);
        api.send("POST", "/api/offers/" + offerId + "/accept", null);
        assertThat(api.status()).as("offer accepted").isEqualTo(200);
        assertThat(api.json().get("status").asString()).isEqualTo("PENDING_PAYMENT");
        api.send("POST", "/api/plans/" + api.json().get("id").asString() + "/payment", null);
        assertThat(api.status()).as("plan paid").isEqualTo(200);
        assertThat(api.json().get("status").asString()).isEqualTo("ACTIVE");
    }

    @Then("my plan is {string}")
    public void myPlanIs(String status) {
        api.token(myToken);
        api.send("GET", "/api/plans", null);
        assertThat(api.status()).isEqualTo(200);
        assertThat(api.json().get(0).get("status").asString()).isEqualTo(status);
    }

    @Given("I received an offer 48 hours ago and did not answer")
    public void iReceivedAnOffer48HoursAgoAndDidNotAnswer() {
        iHaveAValidOffer();
        clock.set(clock.instant().plus(rules.offerValidity()));
    }

    @When("the waiting list is processed for a new request")
    public void theWaitingListIsProcessed() {
        // Nothing runs the sweep in the test profile and no endpoint exposes it (SCRUM-55): a newcomer asking for the
        // same plan makes the server process the list, as the sweep does. The newcomer is of the last tier, so the
        // applicant behind me keeps their place.
        askForPlan(applicant(STAFF));
    }

    @Then("my request is {string}")
    public void myRequestIs(String status) {
        assertThat(myRequest(myToken).get("status").asString()).isEqualTo(status);
    }

    @When("I decline it")
    public void iDeclineIt() {
        api.token(myToken);
        api.send("POST", "/api/offers/" + offerId + "/decline", null);
        assertThat(api.status()).as("offer declined").isEqualTo(204);
    }

    @Then("the next applicant receives the offer")
    public void theNextApplicantReceivesTheOffer() {
        JsonNode request = myRequest(nextToken);
        assertThat(request.get("status").asString()).isEqualTo("OFFERED");
        assertThat(request.get("offeredBikeId").asString()).isEqualTo(bike);
        assertThat(fleet.bikeAsOperator(bike).get("state").asString()).isEqualTo("RESERVED");
    }

    @Then("I see my request {string} in position {int}")
    public void iSeeMyRequestInPosition(String status, int position) {
        JsonNode request = myRequest(myToken);
        assertThat(request.get("status").asString()).isEqualTo(status);
        assertThat(request.get("position").asInt()).isEqualTo(position);
        assertThat(myRequest(nextToken).get("position").asInt()).as("the applicant behind").isEqualTo(position + 1);
    }

    @When("I leave the waiting list")
    public void iLeaveTheWaitingList() {
        String requestId = myRequest(myToken).get("id").asString();
        api.send("POST", "/api/waiting-list-requests/" + requestId + "/withdraw", null);
        assertThat(api.status()).as("left the list").isEqualTo(204);
    }

    @Then("the applicant behind me is in position {int}")
    public void theApplicantBehindMeIsInPosition(int position) {
        JsonNode request = myRequest(nextToken);
        assertThat(request.get("status").asString()).isEqualTo("WAITING");
        assertThat(request.get("position").asInt()).isEqualTo(position);
    }

    // ---- helpers

    /**
     * Nothing open in the list of the type, before and after a scenario: the database is shared by the whole run, so
     * requests and offers of other scenarios would be offered the bikes freed here (QA Manual 5.3). Their bikes go out
     * of service, so a bike offered by an old offer never answers for this scenario's.
     */
    private void endOpenRequests() {
        jdbc.update("UPDATE bikes SET state = 'MAINTENANCE' WHERE id IN (SELECT offered_bike_id"
            + " FROM waiting_list_requests WHERE bike_type = ? AND status = 'OFFERED')", TYPE);
        jdbc.update("UPDATE waiting_list_requests SET status = 'EXPIRED', offered_bike_id = NULL,"
            + " offer_expires_at = NULL WHERE bike_type = ? AND status IN ('WAITING', 'OFFERED')", TYPE);
    }

    /** Registers an end user of the group through the API; returns their token. */
    private String applicant(String group) {
        String email = "offer." + fleet.suffix().toLowerCase() + "." + emails.size() + "@uvs.example";
        emails.add(email);
        api.token(null);
        api.send("POST", "/api/auth/register",
            Map.of("email", email, "password", PASSWORD, "fullName", "Applicant", "group", group));
        assertThat(api.status()).as("applicant registered").isEqualTo(201);
        return api.json().get("token").asString();
    }

    private void askForPlan(String token) {
        api.token(token);
        api.send("POST", "/api/plans", Map.of("planType", "MONTH", "bikeType", TYPE));
        assertThat(api.status()).isEqualTo(201);
        assertThat(api.json().get("outcome").asString()).isEqualTo("WAITING");
    }

    /** The request of one applicant; the first one of their own list. */
    private JsonNode myRequest(String token) {
        api.token(token);
        api.send("GET", "/api/waiting-list-requests", null);
        assertThat(api.status()).isEqualTo(200);
        return api.json().get(0);
    }
}
