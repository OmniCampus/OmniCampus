package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.CampusNode;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

public class SmokeSteps {

    private CampusNode node;
    private Role requestedRole;
    private String jwtToken;
    private final JwtTokenProvider tokenProvider =
        new JwtTokenProvider("0123456789012345678901234567890123456789012345678901234567890123", 3600000L);

    @Given("a campus node with status {string}")
    public void aCampusNodeWithStatus(String status) {
        node = new CampusNode("test-node", "Test Node", status);
    }

    @Then("the campus node status is {string}")
    public void theCampusNodeStatusIs(String expectedStatus) {
        assertThat(node.getStatus()).isEqualTo(expectedStatus);
    }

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
