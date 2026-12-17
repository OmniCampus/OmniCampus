package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.UserGroup;
import tools.jackson.databind.JsonNode;

/** Steps of SCRUM-67: end users declare priority criteria and the client manager verifies them. */
public class PriorityProfileSteps {

    private static final String OWNER_NAME = "Priority Owner";

    private final ApiSession api;
    private final FleetFixture fleet;

    private String ownerEmail;
    private String ownerToken;
    private String managerToken;
    private String claimId;

    public PriorityProfileSteps(ApiSession api, FleetFixture fleet) {
        this.api = api;
        this.fleet = fleet;
    }

    @Given("I am registered as a student")
    public void iAmRegisteredAsAStudent() {
        registerOwner(UserGroup.STUDENT);
    }

    @Given("I am registered as staff")
    public void iAmRegisteredAsStaff() {
        registerOwner(UserGroup.STAFF);
    }

    @Given("another end user declared reduced mobility")
    public void anotherEndUserDeclaredReducedMobility() {
        logIn(register("other", UserGroup.STUDENT));
        declare("REDUCED_MOBILITY");
        assertThat(api.status()).isEqualTo(201);
    }

    @When("I declare reduced mobility")
    public void iDeclareReducedMobility() {
        declareAsOwner("REDUCED_MOBILITY");
    }

    @When("I declare a social support grant")
    public void iDeclareASocialSupportGrant() {
        declareAsOwner("SOCIAL_SUPPORT_GRANT");
    }

    @When("I declare living more than 3 km from campus")
    public void iDeclareLivingMoreThanThreeKm() {
        declareAsOwner("DISTANCE_OVER_3_KM");
    }

    @When("the client manager verifies my claim")
    public void theClientManagerVerifiesMyClaim() {
        decide(200, "VERIFIED", null);
    }

    @When("the client manager verifies my claim again")
    public void theClientManagerVerifiesMyClaimAgain() {
        api.expectRejection("claim already decided");
        decide(409, "VERIFIED", null);
    }

    @When("the client manager rejects my claim with the reason {string}")
    public void theClientManagerRejectsMyClaim(String reason) {
        decide(200, "REJECTED", reason);
    }

    @When("the client manager rejects my claim without a reason")
    public void theClientManagerRejectsMyClaimWithoutAReason() {
        api.expectRejection("rejection reason required");
        decide(409, "REJECTED", null);
    }

    @When("I am an operator")
    public void iAmAnOperator() {
        logIn(fleet.newUser(Role.OPERATOR, "Operator").getEmail());
    }

    @When("I try to read the pending claims")
    public void iTryToReadThePendingClaims() {
        api.send("GET", "/api/client/priority-claims", null);
    }

    @When("the client manager reads the pending claims")
    public void theClientManagerReadsThePendingClaims() {
        api.token(managerToken());
        api.send("GET", "/api/client/priority-claims", null);
        assertThat(api.status()).isEqualTo(200);
    }

    @Then("my profile shows the claim with the status {string}")
    public void myProfileShowsTheClaimWithTheStatus(String status) {
        JsonNode claim = claimOfMyProfile();
        assertThat(claim.get("criterion").asString()).isNotBlank();
        assertThat(claim.get("status").asString()).isEqualTo(status);
    }

    @Then("my priority tier is {int}")
    public void myPriorityTierIs(int tier) {
        assertThat(myProfile().get("tier").asInt()).isEqualTo(tier);
    }

    @Then("the claim is listed for the claimant")
    public void theClaimIsListedForTheClaimant() {
        for (JsonNode claim : api.json()) {
            if (claim.get("id").asString().equals(claimId)) {
                assertThat(claim.get("claimantName").asString()).isEqualTo(OWNER_NAME);
                assertThat(claim.get("claimantEmail").asString()).isEqualTo(ownerEmail);
                return;
            }
        }
        throw new AssertionError("claim " + claimId + " is not in the review queue");
    }

    private void registerOwner(UserGroup group) {
        ownerEmail = register("owner", group);
        ownerToken = logIn(ownerEmail);
    }

    /** Registers an end user of the group through the API; returns their email. */
    private String register(String prefix, UserGroup group) {
        String email = prefix + "-" + UUID.randomUUID() + "@uvs.example";
        api.send("POST", "/api/auth/register", Map.of("email", email, "fullName", OWNER_NAME,
            "password", FleetFixture.PASSWORD, "group", group.name()));
        assertThat(api.status()).isEqualTo(201);
        return email;
    }

    private void declareAsOwner(String criterion) {
        api.token(ownerToken);
        declare(criterion);
    }

    private void declare(String criterion) {
        api.send("POST", "/api/me/priority-claims", Map.of("criterion", criterion));
        if (api.status() == 201) {
            claimId = api.json().get("id").asString();
        }
    }

    private void decide(int expectedStatus, String decision, String reason) {
        api.token(managerToken());
        Map<String, Object> body = new HashMap<>();
        body.put("decision", decision);
        if (reason != null) {
            body.put("reason", reason);
        }
        api.send("POST", "/api/client/priority-claims/" + claimId + "/decision", body);
        assertThat(api.status()).isEqualTo(expectedStatus);
    }

    private JsonNode myProfile() {
        api.token(ownerToken);
        api.send("GET", "/api/me", null);
        assertThat(api.status()).isEqualTo(200);
        return api.json();
    }

    private JsonNode claimOfMyProfile() {
        for (JsonNode claim : myProfile().get("claims")) {
            if (claim.get("id").asString().equals(claimId)) {
                return claim;
            }
        }
        throw new AssertionError("claim " + claimId + " is not in the profile");
    }

    private String managerToken() {
        if (managerToken == null) {
            managerToken = logIn(fleet.newUser(Role.CLIENT_MANAGER, "Client Manager").getEmail());
        }
        return managerToken;
    }

    /** The single credentials -> login -> token sequence of these steps. */
    private String logIn(String email) {
        api.credentials(email, FleetFixture.PASSWORD);
        api.send("POST", "/api/auth/login", Map.of("email", email, "password", FleetFixture.PASSWORD));
        assertThat(api.status()).isEqualTo(200);
        String token = api.json().get("token").asString();
        api.token(token);
        return token;
    }
}
