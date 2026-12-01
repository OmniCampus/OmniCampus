package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;
import tools.jackson.databind.JsonNode;

public class AvailabilitySteps {

    private static final String DEPOT = "Depot";

    private final ApiSession api;
    private final JwtTokenProvider tokens;
    private final JdbcTemplate jdbc;

    // Terminal names and frame numbers are unique and the DB is shared across the run.
    private final String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    private final Map<String, String> terminalIds = new HashMap<>();
    private int bikes;

    public AvailabilitySteps(ApiSession api, JwtTokenProvider tokens, JdbcTemplate jdbc) {
        this.api = api;
        this.tokens = tokens;
        this.jdbc = jdbc;
    }

    @Given("the terminal {string} has {int} available e-bikes and {int} e-bike in maintenance")
    public void availableAndMaintenance(String terminal, int available, int maintenance) {
        terminal(terminal);
        dock(terminal, available, "E_BIKE", "AVAILABLE", "SHORT");
        dock(terminal, maintenance, "E_BIKE", "MAINTENANCE", "SHORT");
    }

    @Given("the terminal {string} has {int} available e-bikes and {int} available cargo bike")
    public void availableByType(String terminal, int eBikes, int cargoBikes) {
        terminal(terminal);
        dock(terminal, eBikes, "E_BIKE", "AVAILABLE", "SHORT");
        dock(terminal, cargoBikes, "CARGO_BIKE", "AVAILABLE", "SHORT");
    }

    @Given("a bike that is reserved, in use, in maintenance, retired or held by a rental plan")
    public void bikesNobodyCanTake() {
        terminal(DEPOT);
        dock(DEPOT, 1, "E_BIKE", "RESERVED", "SHORT");
        dock(DEPOT, 1, "E_BIKE", "IN_USE", "SHORT");
        dock(DEPOT, 1, "E_BIKE", "MAINTENANCE", "SHORT");
        dock(DEPOT, 1, "E_BIKE", "RETIRED", "SHORT");
        // A plan bike is kept for the plan pool, so it is never offered for short use.
        dock(DEPOT, 1, "E_BIKE", "AVAILABLE", "PLAN");
    }

    @When("I search for available bikes")
    public void iSearchForAvailableBikes() {
        asEndUser();
        api.send("GET", "/api/terminals", null);
        assertThat(api.status()).isEqualTo(200);
    }

    @When("I filter by the type {string}")
    public void iFilterByTheType(String type) {
        asEndUser();
        api.send("GET", "/api/terminals?type=" + type, null);
        assertThat(api.status()).isEqualTo(200);
    }

    @Then("the terminal {string} shows {int} available e-bikes")
    public void showsAvailableEBikes(String terminal, int expected) {
        JsonNode listed = listed(terminal);
        assertThat(listed.get("availableBikes").asInt()).isEqualTo(expected);
        assertThat(listed.get("availableByType").get("E_BIKE").asInt()).isEqualTo(expected);
    }

    @Then("the terminal {string} shows {int} available bike")
    public void showsAvailableBike(String terminal, int expected) {
        assertThat(listed(terminal).get("availableBikes").asInt()).isEqualTo(expected);
    }

    @Then("that bike is not counted as available")
    public void thatBikeIsNotCountedAsAvailable() {
        JsonNode listed = listed(DEPOT);
        assertThat(listed.get("availableBikes").asInt()).isZero();
        // Five bikes nobody can take, of which the one in use is out riding, not in a dock.
        assertThat(listed.get("freeDocks").asInt()).isEqualTo(12 - 4);
    }

    private void terminal(String name) {
        api.token(tokens.generateToken("operator@uvs.example", Role.OPERATOR));
        api.send("POST", "/api/terminals",
            Map.of("name", name + " " + suffix, "docks", 12, "latitude", 40.6303, "longitude", -8.6575));
        assertThat(api.status()).isEqualTo(201);
        terminalIds.put(name, api.json().get("id").asString());
    }

    /** Registers bikes through the API, then sets the state directly: the lifecycle commands are SCRUM-72. */
    private void dock(String terminal, int count, String type, String state, String usage) {
        api.token(tokens.generateToken("operator@uvs.example", Role.OPERATOR));
        for (int i = 0; i < count; i++) {
            api.send("POST", "/api/bikes", Map.of("frameNumber", "AV-" + suffix + "-" + bikes++,
                "type", type, "usage", usage, "terminalId", terminalIds.get(terminal)));
            assertThat(api.status()).isEqualTo(201);
            // A ridden bike is not in a dock, so it has no terminal; the bike also gets fresh telemetry, as if the
            // simulator had just reported it (BR-04, SCRUM-81).
            jdbc.update("UPDATE bikes SET state = ?, last_telemetry_at = now(), battery_pct = 80,"
                + " terminal_id = CASE WHEN ? = 'IN_USE' THEN NULL ELSE terminal_id END WHERE id = ?",
                state, state, api.json().get("id").asString());
        }
    }

    private void asEndUser() {
        api.token(tokens.generateToken("ines.carvalho@uvs.example", Role.END_USER));
    }

    private JsonNode listed(String terminal) {
        String id = terminalIds.get(terminal);
        for (JsonNode t : api.json()) {
            if (t.get("id").asString().equals(id)) {
                return t;
            }
        }
        throw new AssertionError("terminal " + terminal + " not listed");
    }
}
