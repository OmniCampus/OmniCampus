package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.springframework.stereotype.Component;

import io.cucumber.spring.ScenarioScope;
import tools.jackson.databind.JsonNode;

/** The fines of the scenario's user, read through the API (BR-19); the single assertion of an overtime fine. */
@Component
@ScenarioScope
public class Fines {

    private final ApiSession api;
    private final FleetFixture fleet;

    public Fines(ApiSession api, FleetFixture fleet) {
        this.api = api;
        this.fleet = fleet;
    }

    /** The caller's fines. */
    public JsonNode ofTheUser() {
        api.token(fleet.myToken());
        api.send("GET", "/api/fines", null);
        assertThat(api.status()).as("fines listed").isEqualTo(200);
        return api.json();
    }

    /** The user has exactly one unpaid overtime fine of this amount for the ride. */
    public void assertOvertimeFine(String rideId, BigDecimal amount) {
        JsonNode fines = ofTheUser();
        assertThat(fines.size()).as("one fine").isEqualTo(1);
        JsonNode fine = fines.get(0);
        assertThat(fine.get("type").asString()).isEqualTo("OVERTIME");
        assertThat(fine.get("amount").decimalValue()).isEqualByComparingTo(amount);
        assertThat(fine.get("rideId").asString()).isEqualTo(rideId);
        assertThat(fine.get("status").asString()).isEqualTo("UNPAID");
    }

    public void assertNoFine() {
        assertThat(ofTheUser().size()).as("no fine").isZero();
    }
}
