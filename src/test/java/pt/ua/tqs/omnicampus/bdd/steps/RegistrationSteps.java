package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;

public class RegistrationSteps {

    private static final String FULL_NAME = "Ines Carvalho";
    private static final String PASSWORD = "securepassword123";

    private final ApiSession api;
    private final AppUserRepository users;

    @Value("${app.registration.allowed-domains}")
    private String allowedDomains;

    public RegistrationSteps(ApiSession api, AppUserRepository users) {
        this.api = api;
        this.users = users;
    }

    @Given("no account exists for {string}")
    public void noAccountExistsFor(String email) {
        // No delete API exists; the DB is shared across the run, so clean up directly.
        users.findByEmail(email).ifPresent(users::delete);
        api.credentials(email, PASSWORD);
    }

    @Given("an account already exists for {string}")
    public void anAccountAlreadyExistsFor(String email) {
        api.credentials(email, PASSWORD);
        if (!users.existsByEmail(email)) {
            register(email);
            assertThat(api.status()).isEqualTo(201);
        }
    }

    @Given("the client only allows the email domain {string}")
    public void theClientOnlyAllowsTheEmailDomain(String domain) {
        assertThat(allowedDomains).isEqualTo(domain);
    }

    @When("I register with that email, my full name and a valid password")
    public void iRegisterWithThatEmail() {
        register(api.email());
    }

    @When("I register again with that email")
    public void iRegisterAgainWithThatEmail() {
        register(api.email());
    }

    @When("I register with {string}")
    public void iRegisterWith(String email) {
        api.credentials(email, PASSWORD);
        register(email);
    }

    @Then("my account is created with the role {string}")
    public void myAccountIsCreatedWithTheRole(String role) {
        assertThat(api.status()).isEqualTo(201);
        assertThat(api.json().get("email").asString()).isEqualTo(api.email());
        assertThat(api.json().get("role").asString()).isEqualTo(role);
    }

    @Then("I can log in with those credentials")
    public void iCanLogInWithThoseCredentials() {
        api.send("POST", "/api/auth/login", Map.of("email", api.email(), "password", api.password()));
        assertThat(api.status()).isEqualTo(200);
        api.token(api.json().get("token").asString());
        assertThat(api.token()).isNotBlank();
    }

    @Then("the registration is rejected with the message {string}")
    public void theRegistrationIsRejectedWithTheMessage(String message) {
        assertThat(api.status()).isEqualTo(message.equals("email already in use") ? 409 : 400);
        assertThat(api.json().get("detail").asString()).isEqualTo(message);
    }

    private void register(String email) {
        api.send("POST", "/api/auth/register",
            Map.of("email", email, "fullName", FULL_NAME, "password", PASSWORD));
    }
}
