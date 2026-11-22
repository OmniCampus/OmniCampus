package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;
import tools.jackson.databind.JsonNode;

public class TerminalSteps {

    private final ApiSession api;
    private final TerminalRepository terminals;

    // Names are globally unique and the DB is shared, so the Gherkin name gets a per-scenario suffix.
    private final String suffix = UUID.randomUUID().toString();
    private String terminalId;

    public TerminalSteps(ApiSession api, TerminalRepository terminals) {
        this.api = api;
        this.terminals = terminals;
    }

    @Given("the terminal {string} exists")
    public void theTerminalExists(String name) {
        register(name, 12);
        assertThat(api.status()).isEqualTo(201);
        terminalId = api.json().get("id").asString();
    }

    @Given("the terminal {string} holds {int} bikes")
    public void theTerminalHoldsBikes(String name, int bikes) {
        theTerminalExists(name);
        // No bikes API exists yet, so set the count directly.
        terminals.findById(terminalId).ifPresent(t -> {
            t.setBikeCount(bikes);
            terminals.save(t);
        });
    }

    @When("I register the terminal {string} with {int} charging docks at a valid location")
    public void iRegisterTheTerminal(String name, int docks) {
        register(name, docks);
    }

    @When("I register another terminal named {string}")
    public void iRegisterAnotherTerminalNamed(String name) {
        register(name, 5);
    }

    @When("I register a terminal with {int} docks")
    public void iRegisterATerminalWithDocks(int docks) {
        register("Invalid", docks);
    }

    @When("I deactivate it")
    public void iDeactivateIt() {
        api.send("PATCH", "/api/terminals/" + terminalId + "/deactivate", null);
    }

    @Then("the terminal appears in the list with {int} free docks")
    public void theTerminalAppearsInTheList(int free) {
        assertThat(api.status()).isEqualTo(201);
        assertThat(listed().get("freeDocks").asInt()).isEqualTo(free);
    }

    @Then("the registration is rejected")
    public void theRegistrationIsRejected() {
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.json().get("detail").asString()).isEqualTo("terminal name already in use");
    }

    @Then("the registration is rejected with a validation error")
    public void theRegistrationIsRejectedWithAValidationError() {
        assertThat(api.status()).isEqualTo(400);
        assertThat(api.contentType()).startsWith("application/problem+json");
    }

    @Then("the operation is rejected")
    public void theOperationIsRejected() {
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.json().get("detail").asString()).isEqualTo("terminal still holds bikes");
        assertThat(listed().get("active").asBoolean()).isTrue();
    }

    private void register(String name, int docks) {
        api.send("POST", "/api/terminals",
            Map.of("name", name + " " + suffix, "docks", docks, "latitude", 40.6303, "longitude", -8.6575));
        if (api.status() == 201) {
            terminalId = api.json().get("id").asString();
        }
    }

    private JsonNode listed() {
        api.send("GET", "/api/terminals", null);
        assertThat(api.status()).isEqualTo(200);
        for (JsonNode t : api.json()) {
            if (t.get("id").asString().equals(terminalId)) {
                return t;
            }
        }
        throw new AssertionError("terminal " + terminalId + " not listed");
    }
}
