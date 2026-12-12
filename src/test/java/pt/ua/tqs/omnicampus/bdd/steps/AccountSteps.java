package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-69. The admin is seeded with the user repository, as registration only creates end users; the
 * account they manage registers, logs in and is managed through the REST API.
 */
public class AccountSteps {

    private static final String PASSWORD = "securepassword123";

    private final ApiSession api;
    private final FleetFixture fleet;

    private AppUser admin;
    private String email;
    private String userId;
    private String hisToken;
    private final List<String> disabledAdmins = new ArrayList<>();

    public AccountSteps(ApiSession api, FleetFixture fleet) {
        this.api = api;
        this.fleet = fleet;
    }

    @Given("I am a platform admin")
    public void iAmAPlatformAdmin() {
        admin = fleet.newUser(Role.ADMIN, "Platform Admin");
    }

    @Given("{string} registered an account")
    public void registeredAnAccount(String fullName) {
        email = "leonor." + fleet.suffix().toLowerCase() + "@uvs.example";
        api.token(null);
        api.send("POST", "/api/auth/register", Map.of("email", email, "fullName", fullName + " " + fleet.suffix(),
            "password", PASSWORD));
        assertThat(api.status()).isEqualTo(201);
        userId = api.json().get("id").asString();
    }

    @Given("{string} registered an account and logged in")
    public void registeredAndLoggedIn(String fullName) {
        registeredAnAccount(fullName);
        hisToken = login().get("token").asString();
    }

    @When("I search the accounts for {string}")
    public void iSearchTheAccountsFor(String query) {
        search(query + " " + fleet.suffix());
    }

    @When("I search the accounts for her email")
    public void iSearchTheAccountsForHerEmail() {
        search(email);
    }

    @Then("I see her account with the role {string} and the status enabled")
    public void iSeeHerAccount(String role) {
        assertThat(api.status()).isEqualTo(200);
        assertThat(api.json().size()).isEqualTo(1);
        JsonNode account = api.json().get(0);
        assertThat(account.get("id").asString()).isEqualTo(userId);
        assertThat(account.get("email").asString()).isEqualTo(email);
        assertThat(account.get("role").asString()).isEqualTo(role);
        assertThat(account.get("enabled").asBoolean()).isTrue();
    }

    @When("I change her role to {string}")
    public void iChangeHerRoleTo(String role) {
        changeRole(userId, role);
        assertThat(api.status()).isEqualTo(200);
        assertThat(api.json().get("role").asString()).isEqualTo(role);
    }

    @Then("she logs in with the role {string}")
    public void sheLogsInWithTheRole(String role) {
        assertThat(login().get("role").asString()).isEqualTo(role);
    }

    @When("I disable her account")
    public void iDisableHerAccount() {
        setEnabled(userId, false);
        assertThat(api.status()).isEqualTo(200);
        assertThat(api.json().get("enabled").asBoolean()).isFalse();
    }

    @Then("she cannot log in, with the message {string}")
    public void sheCannotLogIn(String message) {
        api.token(null);
        api.send("POST", "/api/auth/login", Map.of("email", email, "password", PASSWORD));
        assertThat(api.status()).isEqualTo(401);
        assertThat(api.json().get("detail").asString()).isEqualTo(message);
    }

    @Then("the token she had is no longer accepted")
    public void theTokenSheHadIsNoLongerAccepted() {
        api.token(hisToken);
        api.send("GET", "/api/me", null);
        assertThat(api.status()).isEqualTo(401);
    }

    /** Every other enabled admin is disabled through the API, so the rule is tested against this admin alone. */
    @Given("I am the only enabled admin")
    public void iAmTheOnlyEnabledAdmin() {
        api.token(adminToken());
        api.send("GET", "/api/users?role=ADMIN", null);
        assertThat(api.status()).isEqualTo(200);
        List<String> others = new ArrayList<>();
        api.json().forEach(account -> {
            if (account.get("enabled").asBoolean() && !account.get("id").asString().equals(admin.getId())) {
                others.add(account.get("id").asString());
            }
        });
        others.forEach(id -> {
            setEnabled(id, false);
            assertThat(api.status()).isEqualTo(200);
            disabledAdmins.add(id);
        });
    }

    /** The admins the scenario disabled are enabled again through the API: other tests share the database. */
    @After("@SCRUM-69")
    public void enableTheOtherAdminsAgain() {
        disabledAdmins.forEach(id -> {
            setEnabled(id, true);
            assertThat(api.status()).isEqualTo(200);
        });
    }

    @When("I try to change my own role to {string}")
    public void iTryToChangeMyOwnRoleTo(String role) {
        changeRole(admin.getId(), role);
    }

    @When("I try to disable my own account")
    public void iTryToDisableMyOwnAccount() {
        setEnabled(admin.getId(), false);
    }

    @Then("it is rejected with {string}")
    public void itIsRejectedWith(String message) {
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.json().get("detail").asString()).isEqualTo(message);
    }

    @Then("her account history shows both changes, made by me")
    public void herAccountHistoryShowsBothChanges() {
        api.token(adminToken());
        api.send("GET", "/api/users/" + userId + "/changes", null);
        assertThat(api.status()).isEqualTo(200);
        assertThat(api.json().size()).isEqualTo(2);
        List<String> changes = new ArrayList<>();
        api.json().forEach(change -> {
            assertThat(change.get("changedBy").asString()).isEqualTo(admin.getId());
            assertThat(change.get("changedAt").asString()).isNotBlank();
            changes.add(change.get("field").asString() + ":" + change.get("oldValue").asString() + "->"
                + change.get("newValue").asString());
        });
        assertThat(changes).containsExactly("ROLE:END_USER->TECHNICIAN", "ENABLED:true->false");
    }

    private void search(String query) {
        api.token(adminToken());
        api.send("GET", "/api/users?query=" + URLEncoder.encode(query, StandardCharsets.UTF_8), null);
    }

    private void changeRole(String id, String role) {
        api.token(adminToken());
        api.send("PATCH", "/api/users/" + id + "/role", Map.of("role", role));
    }

    private void setEnabled(String id, boolean enabled) {
        api.token(adminToken());
        api.send("PATCH", "/api/users/" + id + "/status", Map.of("enabled", enabled));
    }

    private JsonNode login() {
        api.token(null);
        api.send("POST", "/api/auth/login", Map.of("email", email, "password", PASSWORD));
        assertThat(api.status()).isEqualTo(200);
        return api.json();
    }

    private String adminToken() {
        return fleet.tokenFor(admin.getEmail(), Role.ADMIN);
    }
}
