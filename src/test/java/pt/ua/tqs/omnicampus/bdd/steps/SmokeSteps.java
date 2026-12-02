package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

public class SmokeSteps {

    private Role requestedRole;
    private String jwtToken;
    private final JwtTokenProvider tokenProvider =
        new JwtTokenProvider("0123456789012345678901234567890123456789012345678901234567890123", 3600000L);

    @Given("a user registered with role {string}")
    public void aUserRegisteredWithRole(String roleStr) {
        this.requestedRole = Role.valueOf(roleStr);
    }

    @When("the user requests an authentication token")
    public void theUserRequestsAnAuthenticationToken() {
        this.jwtToken = tokenProvider.generateToken("user@ua.pt", requestedRole);
    }

    @Then("the generated token belongs to role {string}")
    public void theGeneratedTokenBelongsToRole(String expectedRoleStr) {
        assertThat(tokenProvider.validateToken(jwtToken)).isTrue();
        assertThat(tokenProvider.getRoleFromToken(jwtToken).name()).isEqualTo(expectedRoleStr);
    }
}
