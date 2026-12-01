package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.UserGroup;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import tools.jackson.databind.JsonNode;

/** Steps of SCRUM-67: end users declare priority criteria and the client manager verifies them. */
public class PriorityProfileSteps {

    private static final String PASSWORD = "securepassword123";
    private static final String OWNER_NAME = "Priority Owner";

    private final ApiSession api;
    private final AppUserRepository users;
    private final PasswordEncoder encoder;

    private String ownerEmail;
    private String ownerToken;
    private String managerToken;
    private String claimId;

    public PriorityProfileSteps(ApiSession api, AppUserRepository users, PasswordEncoder encoder) {
        this.api = api;
        this.users = users;
        this.encoder = encoder;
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
        logIn(seed(newEmail("other"), UserGroup.STUDENT, Role.END_USER));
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

    @When("the client manager verifies my referral")
    public void theClientManagerVerifiesMyReferral() {
        decide(200, "VERIFIED", null);
    }

    @When("the client manager verifies my referral again")
    public void theClientManagerVerifiesMyReferralAgain() {
        api.expectRejection("claim already decided");
        decide(409, "VERIFIED", null);
    }

    @When("the client manager rejects my referral with the reason {string}")
    public void theClientManagerRejectsMyReferral(String reason) {
        decide(200, "REJECTED", reason);
    }

    @When("the client manager rejects my referral without a reason")
    public void theClientManagerRejectsMyReferralWithoutAReason() {
        api.expectRejection("rejection reason required");
        decide(409, "REJECTED", null);
    }

    @When("I am an operator")
    public void iAmAnOperator() {
        logIn(seed(newEmail("operator"), UserGroup.STAFF, Role.OPERATOR));
    }

    @When("I try to read the pending referrals")
    public void iTryToReadThePendingReferrals() {
        api.send("GET", "/api/client/priority-claims", null);
    }

    @When("the client manager reads the pending referrals")
    public void theClientManagerReadsThePendingReferrals() {
        api.token(managerToken());
        api.send("GET", "/api/client/priority-claims", null);
        assertThat(api.status()).isEqualTo(200);
    }

    @Then("my profile shows the referral with the status {string}")
    public void myProfileShowsTheReferralWithTheStatus(String status) {
        JsonNode claim = claimOfMyProfile();
        assertThat(claim.get("criterion").asString()).isNotBlank();
        assertThat(claim.get("status").asString()).isEqualTo(status);
    }

    @Then("my priority tier is {int}")
    public void myPriorityTierIs(int tier) {
        assertThat(myProfile().get("tier").asInt()).isEqualTo(tier);
    }

    @Then("the referral is listed for the claimant")
    public void theReferralIsListedForTheClaimant() {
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
        String email = newEmail("owner");
        Map<String, Object> body = new HashMap<>();
        body.put("email", email);
        body.put("fullName", OWNER_NAME);
        body.put("password", PASSWORD);
        body.put("group", group.name());
        api.send("POST", "/api/auth/register", body);
        assertThat(api.status()).isEqualTo(201);
        ownerEmail = email;
        ownerToken = logIn(email);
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
            managerToken = logIn(seed(newEmail("manager"), UserGroup.STAFF, Role.CLIENT_MANAGER));
        }
        return managerToken;
    }

    /**
     * Seeds one account directly and signs it in through the API like the client would. This is the one place a step
     * writes to the database (QA Manual 5.3): only registration exists, and it creates nothing but an END_USER, so the
     * operator, the client manager and the other end user cannot be created over REST; every assertion still goes
     * through the API.
     */
    private String seed(String email, UserGroup group, Role role) {
        return users.save(new AppUser(UUID.randomUUID().toString(), email, encoder.encode(PASSWORD), OWNER_NAME,
            role, group)).getEmail();
    }

    /** The single credentials -> login -> token sequence of these steps. */
    private String logIn(String email) {
        api.credentials(email, PASSWORD);
        api.send("POST", "/api/auth/login", Map.of("email", email, "password", PASSWORD));
        assertThat(api.status()).isEqualTo(200);
        String token = api.json().get("token").asString();
        api.token(token);
        return token;
    }

    private static String newEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@uvs.example";
    }
}
