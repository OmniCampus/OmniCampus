package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import pt.ua.tqs.omnicampus.integration.RecordingPaymentGateway;
import pt.ua.tqs.omnicampus.plans.application.PlanRules;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-53: the holder returns the plan bike by confirming the end of the plan, early or not, and the bike
 * waits for the operator's inspection; or renews the plan in its last 7 days when nobody with a higher priority waits
 * for the bike type (BR-15).
 */
public class PlanReturnSteps {

    private static final String PASSWORD = "securepassword123";

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;
    private final PlanRules rules;
    private final PolicyService policy;
    private final RecordingPaymentGateway gateway;
    private final JdbcTemplate jdbc;

    private String planId;
    private String bikeId;
    private String bikeType;
    private LocalDate endDate;
    private String applicantToken;

    public PlanReturnSteps(ApiSession api, FleetFixture fleet, MutableClock clock, PlanRules rules,
                           PolicyService policy, RecordingPaymentGateway gateway, JdbcTemplate jdbc) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
        this.rules = rules;
        this.policy = policy;
        this.gateway = gateway;
        this.jdbc = jdbc;
    }

    @After("@SCRUM-53")
    public void resetTheClock() {
        clock.reset();
    }

    @Given("I have a paid {string} plan of an {string}")
    public void iHaveAPaidPlanOf(String planType, String type) {
        // The database is shared by the run: nobody else waits for the type and the scenario's bike is the only free
        // one, so it is the one the plan holds.
        jdbc.update("DELETE FROM waiting_list_requests WHERE bike_type = ? AND status = 'WAITING'", type);
        fleet.noFreePlanBike(type);
        String registered = fleet.freePlanBike(type);
        api.token(fleet.myToken());
        api.send("PUT", "/api/me/payment-card", Map.of("cardToken", "tok_visa"));
        assertThat(api.status()).isEqualTo(204);
        api.send("POST", "/api/plans", Map.of("planType", planType, "bikeType", type));
        assertThat(api.status()).isEqualTo(201);
        planId = api.json().get("plan").get("id").asString();
        api.send("POST", "/api/plans/" + planId + "/payment", null);
        assertThat(api.status()).isEqualTo(200);
        assertThat(api.json().get("status").asString()).isEqualTo("ACTIVE");
        bikeId = api.json().get("bikeId").asString();
        assertThat(bikeId).isEqualTo(registered);
        bikeType = type;
        endDate = LocalDate.parse(api.json().get("endDate").asString());
    }

    @Given("my plan ended and its bike is docked at a terminal")
    public void myPlanEndedAndItsBikeIsDocked() {
        today(endDate.plusDays(1));
        assertThat(bikeState()).isEqualTo("RESERVED");
    }

    @Given("I am riding my plan bike")
    public void iAmRidingMyPlanBike() {
        api.token(fleet.myToken());
        api.send("POST", "/api/rides", Map.of("bikeId", bikeId));
        assertThat(api.status()).isEqualTo(201);
        assertThat(bikeState()).isEqualTo("IN_USE");
    }

    @Given("my plan has {int} days left, today included")
    public void myPlanHasDaysLeft(int days) {
        today(endDate.minusDays(days - 1L));
    }

    @Given("a tier {int} applicant waits for an {string}")
    public void aTierApplicantWaitsFor(int tier, String type) {
        applicantToken = switch (tier) {
            case 1 -> applicant("STUDENT", "REDUCED_MOBILITY");
            case 2 -> applicant("STUDENT", "DISTANCE_OVER_3_KM");
            case 3 -> applicant("STUDENT", null);
            default -> applicant("STAFF", null);
        };
        api.token(applicantToken);
        api.send("POST", "/api/plans", Map.of("planType", "MONTH", "bikeType", type));
        assertThat(api.status()).isEqualTo(201);
        assertThat(api.json().get("outcome").asString()).isEqualTo("WAITING");
        assertThat(api.json().get("waitingRequest").get("priorityTier").asInt()).isEqualTo(tier);
    }

    @When("I confirm the end of my plan")
    public void iConfirmTheEndOfMyPlan() {
        api.token(fleet.myToken());
        api.send("POST", "/api/plans/" + planId + "/close", null);
    }

    @When("I renew my plan")
    public void iRenewMyPlan() {
        api.token(fleet.myToken());
        api.send("POST", "/api/plans/" + planId + "/renewal", null);
    }

    @When("the operator activates the bike after the inspection")
    public void theOperatorActivatesTheBike() {
        assertThat(bikeState()).isEqualTo("MAINTENANCE");
        assertThat(fleet.command(bikeId, "activate")).isEqualTo(200);
    }

    @Then("my plan is {string} and its deposit is held until the inspection")
    public void myPlanIsAndItsDepositIsHeld(String status) {
        assertThat(api.status()).isEqualTo(200);
        assertThat(api.json().get("status").asString()).isEqualTo(status);
        assertThat(api.json().get("depositStatus").asString()).isEqualTo("HELD");
        assertThat(gateway.refunds("refund-plan-" + planId + "-0")).isEmpty();
    }

    @Then("my deposit of {bigdecimal} EUR is refunded")
    public void myDepositIsRefunded(BigDecimal deposit) {
        assertThat(myPlan().get("depositStatus").asString()).isEqualTo("REFUNDED");
        assertThat(gateway.refunds("refund-plan-" + planId + "-0")).singleElement()
            .satisfies(refund -> assertThat(refund.amount()).isEqualByComparingTo(deposit));
    }

    @Then("the plan price of {bigdecimal} EUR is not refunded")
    public void thePlanPriceIsNotRefunded(BigDecimal price) {
        assertThat(myPlan().get("price").decimalValue()).isEqualByComparingTo(price);
        // The deposit is the only refund of the plan: nothing of its price goes back (BR-15).
        assertThat(jdbc.queryForObject("SELECT count(*) FROM payments WHERE plan_id = ? AND kind = 'REFUND'",
            Long.class, planId)).isEqualTo(1L);
    }

    @Then("the bike waits for the operator's inspection")
    public void theBikeWaitsForTheInspection() {
        assertThat(bikeState()).isEqualTo("MAINTENANCE");
    }

    @Then("I am told {string}")
    public void iAmTold(String detail) {
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.json().get("detail").asString()).isEqualTo(detail);
    }

    @Then("the renewal is {word}")
    public void theRenewalIs(String outcome) {
        if ("accepted".equals(outcome)) {
            assertThat(api.status()).isEqualTo(200);
            assertThat(LocalDate.parse(api.json().get("endDate").asString())).isAfter(endDate);
        } else {
            iAmTold("plan can be renewed only in its last 7 days");
            assertThat(LocalDate.parse(myPlan().get("endDate").asString())).isEqualTo(endDate);
        }
    }

    @Then("my plan continues for another {string} and {bigdecimal} EUR is charged")
    public void myPlanContinuesForAnother(String planType, BigDecimal price) {
        assertThat(api.status()).isEqualTo(200);
        LocalDate renewedEnd = policy.calendar().endOf(PlanType.valueOf(planType), endDate.plusDays(1));
        assertThat(LocalDate.parse(api.json().get("endDate").asString())).isEqualTo(renewedEnd);
        assertThat(api.json().get("status").asString()).isEqualTo("ACTIVE");
        assertThat(api.json().get("depositStatus").asString()).isEqualTo("HELD");
        // The renewal is charged under a key of its own (BR-25).
        assertThat(gateway.charges("renewal-plan-" + planId + "-0")).singleElement()
            .satisfies(charge -> assertThat(charge.amount()).isEqualByComparingTo(price));
    }

    @Then("the applicant receives the offer of the bike")
    public void theApplicantReceivesTheOffer() {
        api.token(applicantToken);
        api.send("GET", "/api/waiting-list-requests", null);
        assertThat(api.status()).isEqualTo(200);
        JsonNode request = api.json().get(0);
        assertThat(request.get("bikeType").asString()).isEqualTo(bikeType);
        assertThat(request.get("status").asString()).isEqualTo("OFFERED");
        assertThat(request.get("offeredBikeId").asString()).isEqualTo(bikeId);
    }

    private void today(LocalDate day) {
        clock.set(day.atTime(LocalTime.NOON).atZone(rules.timeZone()).toInstant());
    }

    private String bikeState() {
        return fleet.bikeAsOperator(bikeId).get("state").asString();
    }

    private JsonNode myPlan() {
        api.token(fleet.myToken());
        api.send("GET", "/api/plans", null);
        assertThat(api.status()).isEqualTo(200);
        return api.json().get(0);
    }

    /** Registers an end user of the group, with the criterion declared and verified (BR-16); returns the token. */
    private String applicant(String group, String verifiedCriterion) {
        String email = "applicant.return." + fleet.suffix().toLowerCase() + "." + System.nanoTime() + "@uvs.example";
        api.token(null);
        api.send("POST", "/api/auth/register",
            Map.of("email", email, "password", PASSWORD, "fullName", "Applicant", "group", group));
        assertThat(api.status()).isEqualTo(201);
        String token = api.json().get("token").asString();
        if (verifiedCriterion != null) {
            api.token(token);
            api.send("POST", "/api/me/priority-claims", Map.of("criterion", verifiedCriterion));
            assertThat(api.status()).isEqualTo(201);
            String claim = api.json().get("id").asString();
            api.token(fleet.tokenFor(fleet.newUser(Role.CLIENT_MANAGER, "Helena Duarte").getEmail(),
                Role.CLIENT_MANAGER));
            api.send("POST", "/api/client/priority-claims/" + claim + "/decision", Map.of("decision", "VERIFIED"));
            assertThat(api.status()).isEqualTo(200);
        }
        return token;
    }
}
