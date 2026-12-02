package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;

public class AccessSteps {

    private static final String PASSWORD = "securepassword123";
    /** A real endpoint of each area; the client and admin ones are placeholders until SCRUM-67 and SCRUM-69. */
    private static final Map<String, String> AREA_PATHS = Map.of(
        "operator", "/api/operator/not-charging-docks",
        "client", "/api/client/overview",
        "admin", "/api/admin/dashboard");

    private final ApiSession api;
    private final AppUserRepository users;
    private final PasswordEncoder encoder;

    public AccessSteps(ApiSession api, AppUserRepository users, PasswordEncoder encoder) {
        this.api = api;
        this.users = users;
        this.encoder = encoder;
    }

    @Given("I am logged in with the role {string}")
    public void iAmLoggedInWithTheRole(String role) {
        String email = seed(Role.valueOf(role)).getEmail();
        api.credentials(email, PASSWORD);
        api.send("POST", "/api/auth/login", Map.of("email", email, "password", PASSWORD));
        assertThat(api.status()).isEqualTo(200);
        api.token(api.json().get("token").asString());
    }

    @Given("I am logged in as an end user")
    public void iAmLoggedInAsAnEndUser() {
        iAmLoggedInWithTheRole("END_USER");
    }

    @Given("I am not logged in")
    public void iAmNotLoggedIn() {
        api.token(null);
    }

    @When("I call an endpoint of the {string} area")
    public void iCallAnEndpointOfTheArea(String area) {
        api.send("GET", AREA_PATHS.get(area), null);
    }

    @When("I call any protected endpoint")
    public void iCallAnyProtectedEndpoint() {
        api.send("GET", AREA_PATHS.get("operator"), null);
    }

    @When("I request the reservations of another user")
    public void iRequestTheReservationsOfAnotherUser() {
        String otherId = seed(Role.END_USER).getId();
        api.send("GET", "/api/reservations?userId=" + otherId, null);
    }

    // Registration only creates END_USER and no role-admin API exists, so seed directly.
    private AppUser seed(Role role) {
        String id = UUID.randomUUID().toString();
        String email = "rbac-" + id + "@uvs.example";
        return users.save(new AppUser(id, email, encoder.encode(PASSWORD), "Access Tester", role));
    }
}
