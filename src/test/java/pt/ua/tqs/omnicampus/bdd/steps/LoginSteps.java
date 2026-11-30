package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;

public class LoginSteps {

    private static final String FULL_NAME = "Ines Carvalho";
    private static final String PASSWORD = "securepassword123";

    private final ApiSession api;
    private final AppUserRepository users;

    public LoginSteps(ApiSession api, AppUserRepository users) {
        this.api = api;
        this.users = users;
    }

    @Given("I am registered with {string}")
    public void iAmRegisteredWith(String email) {
        // The DB is shared across the run: each scenario needs its own account.
        String uniqueEmail = email.substring(0, email.indexOf('@')) + "." + UUID.randomUUID()
            + email.substring(email.indexOf('@'));
        api.credentials(uniqueEmail, PASSWORD);
        api.send("POST", "/api/auth/register",
            Map.of("email", uniqueEmail, "fullName", FULL_NAME, "password", PASSWORD));
        assertThat(api.status()).isEqualTo(201);
    }

    @Given("my account was disabled by an admin")
    public void myAccountWasDisabledByAnAdmin() {
        // No admin API exists yet, so disable through the repository.
        AppUser u = users.findByEmail(api.email()).orElseThrow();
        u.setEnabled(false);
        users.save(u);
    }

    @When("I log in with the correct password")
    public void iLogInWithTheCorrectPassword() {
        login(api.password());
    }

    @When("I log in with a wrong password")
    public void iLogInWithAWrongPassword() {
        login("not-the-password");
    }

    @Then("I receive an access token")
    public void iReceiveAnAccessToken() {
        assertThat(api.status()).isEqualTo(200);
        assertThat(api.json().get("token").asString()).isNotBlank();
    }

    @Then("I am taken to the home page for my role")
    public void iAmTakenToTheHomePageForMyRole() {
        // Over HTTP only the role the client routes on can be checked; the redirect itself is e2e/LoginJourneyIT.
        assertThat(api.json().get("role").asString()).isEqualTo("END_USER");
    }

    @Then("the login is rejected with a generic {string} message")
    public void theLoginIsRejectedWithAGenericMessage(String message) {
        theLoginIsRejected();
        assertThat(api.json().get("detail").asString()).isEqualTo(message);
    }

    @Then("the login is rejected")
    public void theLoginIsRejected() {
        assertThat(api.status()).isEqualTo(401);
        assertThat(api.json().has("detail")).isTrue();
    }

    private void login(String password) {
        api.send("POST", "/api/auth/login", Map.of("email", api.email(), "password", password));
    }
}
