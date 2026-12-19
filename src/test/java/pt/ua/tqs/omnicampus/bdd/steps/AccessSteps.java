package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.Role;

public class AccessSteps {

    /** An endpoint of each area. */
    private static final Map<String, String> AREA_PATHS = Map.of(
        "operator", "/api/operator/not-charging-docks",
        "client", "/api/client/overview",
        "admin", "/api/admin/dashboard");

    private final ApiSession api;
    private final FleetFixture fleet;

    public AccessSteps(ApiSession api, FleetFixture fleet) {
        this.api = api;
        this.fleet = fleet;
    }

    @Given("I am logged in with the role {string}")
    public void iAmLoggedInWithTheRole(String role) {
        String email = fleet.newUser(Role.valueOf(role), "Access Tester").getEmail();
        api.credentials(email, FleetFixture.PASSWORD);
        api.send("POST", "/api/auth/login", Map.of("email", email, "password", FleetFixture.PASSWORD));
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
        String otherId = fleet.newUser(Role.END_USER, "Another User").getId();
        api.send("GET", "/api/reservations?userId=" + otherId, null);
    }
}
