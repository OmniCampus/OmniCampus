package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Map;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import tools.jackson.databind.JsonNode;

/** Steps of SCRUM-74: the operator relocates bikes through the REST API; end users try to reserve them. */
public class RelocationSteps {

    private final ApiSession api;
    private final FleetFixture fleet;

    private AppUser operator;
    private String bike;

    public RelocationSteps(ApiSession api, FleetFixture fleet) {
        this.api = api;
        this.fleet = fleet;
    }

    @Given("a short-use bike at {string} that is {word}")
    public void aShortUseBikeThatIs(String terminal, String state) {
        bike = fleet.availableBike(terminal);
        switch (state) {
            case "AVAILABLE" -> { }
            case "MAINTENANCE" -> assertThat(fleet.command(bike, "deactivate")).isEqualTo(200);
            case "RESERVED" -> assertThat(reserve()).isEqualTo(201);
            case "IN_USE" -> {
                api.token(fleet.tokenFor(fleet.newEndUser(), Role.END_USER));
                api.send("POST", "/api/rides", Map.of("bikeId", bike));
                assertThat(api.status()).isEqualTo(201);
            }
            default -> throw new IllegalArgumentException(state);
        }
    }

    @Given("the terminal {string} has {int} dock and it holds a bike")
    public void theTerminalHasDocksAndHoldsABike(String terminal, int docks) {
        fleet.terminal(terminal, docks);
        fleet.registerBike(terminal, "E_BIKE", "SHORT");
    }

    @When("I relocate it to {string}")
    public void iRelocateItTo(String terminal) {
        String to = fleet.terminal(terminal);
        asOperator();
        api.send("POST", "/api/bikes/" + bike + "/relocations", Map.of("toTerminalId", to));
    }

    @When("I confirm its arrival")
    public void iConfirmItsArrival() {
        asOperator();
        api.send("PATCH", "/api/bikes/" + bike + "/arrival", null);
        assertThat(api.status()).isEqualTo(200);
    }

    @Then("the relocation is started")
    public void theRelocationIsStarted() {
        assertThat(api.status()).isEqualTo(201);
        assertThat(api.json().get("inTransit").asBoolean()).isTrue();
    }

    @Then("the relocation is refused with {string}")
    public void theRelocationIsRefusedWith(String message) {
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.json().get("detail").asString()).isEqualTo(message);
    }

    @Then("a user cannot reserve it")
    public void aUserCannotReserveIt() {
        assertThat(reserve()).isEqualTo(409);
        assertThat(api.json().get("detail").asString()).isEqualTo("bike is no longer available");
    }

    @Then("a user can reserve it")
    public void aUserCanReserveIt() {
        assertThat(reserve()).isEqualTo(201);
    }

    @Then("it is docked at {string}")
    public void itIsDockedAt(String terminal) {
        assertThat(fleet.bikeAsOperator(bike).get("terminalId").asString()).isEqualTo(fleet.terminal(terminal));
    }

    @Then("the bike history shows a relocation from {string} to {string} started by me")
    public void theBikeHistoryShowsARelocation(String from, String to) {
        asOperator();
        api.send("GET", "/api/bikes/" + bike + "/relocations", null);
        assertThat(api.status()).isEqualTo(200);
        assertThat(api.json()).hasSize(1);
        JsonNode relocation = api.json().get(0);
        assertThat(relocation.get("fromTerminalId").asString()).isEqualTo(fleet.terminal(from));
        assertThat(relocation.get("toTerminalId").asString()).isEqualTo(fleet.terminal(to));
        assertThat(relocation.get("startedBy").asString()).isEqualTo(operator.getId());
        assertThat(relocation.get("inTransit").asBoolean()).isFalse();
    }

    /** A new end user reserves the bike from 10 to 40 minutes from now; returns the status. */
    private int reserve() {
        api.token(fleet.tokenFor(fleet.newEndUser(), Role.END_USER));
        api.send("POST", "/api/reservations", Map.of("bikeId", bike,
            "start", fleet.now().plus(Duration.ofMinutes(10)).toString(),
            "end", fleet.now().plus(Duration.ofMinutes(40)).toString()));
        return api.status();
    }

    /** The relocation records who started it, so the operator of the scenario has an account. */
    private void asOperator() {
        if (operator == null) {
            operator = fleet.newUser(Role.OPERATOR, "Rui Antunes");
        }
        api.token(fleet.tokenFor(operator.getEmail(), Role.OPERATOR));
    }
}
