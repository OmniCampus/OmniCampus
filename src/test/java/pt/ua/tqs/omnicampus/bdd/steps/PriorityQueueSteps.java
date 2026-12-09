package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-55: applicants register, declare their criteria and have them verified through the API, ask for a
 * plan, and a plan bike that becomes free is offered by tier, then by time of request (BR-16, BR-17). The client
 * manager is seeded through the fleet fixture, the exception of QA Manual 5.3.
 */
public class PriorityQueueSteps {

    private static final String DOCK = "Plans";
    private static final String TYPE = "E_BIKE";
    private static final String PASSWORD = "securepassword123";
    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");
    /** The scenarios' requests are made in the week that starts on Monday 2026-11-30. */
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 30);

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;
    private final JdbcTemplate jdbc;

    /** The applicants of the scenario, by label ("tier 2", "09:00", ...), with their tokens. */
    private final Map<String, String> applicants = new LinkedHashMap<>();
    private final Map<String, String> requestTypes = new HashMap<>();
    private String applicantToken;
    private String profile;
    private String freeBike;

    public PriorityQueueSteps(ApiSession api, FleetFixture fleet, MutableClock clock, JdbcTemplate jdbc) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
        this.jdbc = jdbc;
    }

    @After("@SCRUM-55")
    public void resetTheClock() {
        clock.reset();
    }

    // ---- tiers

    @Given("an applicant whose verified profile is {string}")
    public void anApplicantWhoseVerifiedProfileIs(String verifiedProfile) {
        this.profile = verifiedProfile;
        applicantToken = switch (verifiedProfile) {
            case "student with reduced mobility" -> applicant("STUDENT", "REDUCED_MOBILITY");
            case "student with a social support grant" -> applicant("STUDENT", "SOCIAL_SUPPORT_GRANT");
            case "student living more than 3 km from campus" -> applicant("STUDENT", "DISTANCE_OVER_3_KM");
            case "other student" -> applicant("STUDENT", null);
            case "staff member" -> applicant("STAFF", null);
            default -> throw new IllegalArgumentException("unknown profile: " + verifiedProfile);
        };
    }

    @When("the request is registered")
    public void theRequestIsRegistered() {
        scarce("ADAPTED_BIKE");
        askForPlan(applicantToken, "SEMESTER", "ADAPTED_BIKE");
    }

    @Then("it is placed in the priority tier {int}")
    public void itIsPlacedInThePriorityTier(int tier) {
        assertThat(api.json().get("waitingRequest").get("priorityTier").asInt()).as(profile).isEqualTo(tier);
    }

    // ---- order of the offers

    @Given("a tier {int} request made on {word}")
    public void aTierRequestMadeOn(int tier, String day) {
        // Only before the scenario's first request: emptying the list again would remove the requests just made.
        if (applicants.isEmpty()) {
            scarce(TYPE);
        }
        at(MONDAY.with(TemporalAdjusters.nextOrSame(DayOfWeek.valueOf(day.toUpperCase()))), LocalTime.of(9, 0));
        request("tier " + tier, tier, "MONTH");
    }

    @Given("two tier {int} requests, made at {word} and at {word}")
    public void twoTierRequestsMadeAt(int tier, String first, String second) {
        scarce(TYPE);
        at(MONDAY, LocalTime.parse(first));
        request(first, tier, "MONTH");
        at(MONDAY, LocalTime.parse(second));
        request(second, tier, "MONTH");
    }

    @Given("a tier {int} request for a {string} plan made at {word}")
    public void aTierRequestForAPlanMadeAt(int tier, String planType, String time) {
        if (applicants.isEmpty()) {
            scarce(TYPE);
        }
        at(MONDAY, LocalTime.parse(time));
        request(time, tier, planType);
    }

    @When("a plan bike becomes free")
    public void aPlanBikeBecomesFree() {
        freeBike = fleet.registerBike(DOCK, TYPE, "PLAN");
        fleet.activate(freeBike);
    }

    @Then("the tier {int} applicant receives the offer")
    public void theTierApplicantReceivesTheOffer(int tier) {
        onlyThisOneOffered("tier " + tier);
    }

    @Then("the applicant from {word} receives the offer")
    public void theApplicantFromReceivesTheOffer(String time) {
        onlyThisOneOffered(time);
    }

    // ---- only the requested type

    @Given("the only free plan bike is a {string}")
    public void theOnlyFreePlanBikeIsA(String type) {
        scarce(type);
        freeBike = fleet.registerBike(DOCK, type, "PLAN");
    }

    @Given("the first applicant asked for an {string}")
    public void theFirstApplicantAskedForAn(String type) {
        scarce(type);
        request("first", 3, "SEMESTER", type);
        assertThat(api.json().get("waitingRequest").get("position").asInt()).isEqualTo(1);
    }

    @When("the waiting list is processed")
    public void theWaitingListIsProcessed() {
        fleet.activate(freeBike);
    }

    @Then("that applicant keeps their position and receives no offer")
    public void thatApplicantKeepsTheirPositionAndReceivesNoOffer() {
        JsonNode request = myRequest(applicants.get("first"));
        assertThat(request.get("status").asString()).isEqualTo("WAITING");
        assertThat(request.get("position").asInt()).isEqualTo(1);
        assertThat(request.get("offeredBikeId").isNull()).isTrue();
    }

    // ---- helpers

    /**
     * No free plan bike and nobody waiting for the type. The database is shared by the run, so other scenarios leave
     * free plan bikes and waiting requests behind; none of them needs them later.
     */
    private void scarce(String type) {
        fleet.noFreePlanBike(type);
        jdbc.update("DELETE FROM waiting_list_requests WHERE bike_type = ? AND status = 'WAITING'", type);
    }

    private void at(LocalDate day, LocalTime time) {
        clock.set(day.atTime(time).atZone(CAMPUS).toInstant());
    }

    private void request(String label, int tier, String planType) {
        request(label, tier, planType, TYPE);
    }

    private void request(String label, int tier, String planType, String type) {
        String token = switch (tier) {
            case 1 -> applicant("STUDENT", "REDUCED_MOBILITY");
            case 2 -> applicant("STUDENT", "DISTANCE_OVER_3_KM");
            case 3 -> applicant("STUDENT", null);
            default -> applicant("STAFF", null);
        };
        askForPlan(token, planType, type);
        assertThat(api.json().get("waitingRequest").get("priorityTier").asInt()).isEqualTo(tier);
        applicants.put(label, token);
        requestTypes.put(label, type);
    }

    private void askForPlan(String token, String planType, String type) {
        api.token(token);
        api.send("POST", "/api/plans", Map.of("planType", planType, "bikeType", type));
        assertThat(api.status()).isEqualTo(201);
        assertThat(api.json().get("outcome").asString()).isEqualTo("WAITING");
    }

    /** Registers an end user of the group through the API, with the criterion declared and verified; returns the token. */
    private String applicant(String group, String verifiedCriterion) {
        String email = "applicant." + fleet.suffix().toLowerCase() + "." + applicants.size() + "."
            + System.nanoTime() + "@uvs.example";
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
            api.token(managerToken());
            api.send("POST", "/api/client/priority-claims/" + claim + "/decision", Map.of("decision", "VERIFIED"));
            assertThat(api.status()).isEqualTo(200);
        }
        return token;
    }

    private String managerToken() {
        return fleet.tokenFor(fleet.newUser(Role.CLIENT_MANAGER, "Helena Duarte").getEmail(), Role.CLIENT_MANAGER);
    }

    private JsonNode myRequest(String token) {
        api.token(token);
        api.send("GET", "/api/waiting-list-requests", null);
        assertThat(api.status()).isEqualTo(200);
        return api.json().get(0);
    }

    private void onlyThisOneOffered(String label) {
        assertThat(applicants).containsKey(label);
        applicants.forEach((other, token) -> {
            JsonNode request = myRequest(token);
            if (other.equals(label)) {
                assertThat(request.get("status").asString()).as(other).isEqualTo("OFFERED");
                assertThat(request.get("offeredBikeId").asString()).isEqualTo(freeBike);
            } else {
                assertThat(request.get("status").asString()).as(other).isEqualTo("WAITING");
            }
        });
    }
}
