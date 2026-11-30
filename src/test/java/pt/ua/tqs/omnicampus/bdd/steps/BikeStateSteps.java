package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.en.Given;

/** A bike in a given lifecycle state, reached through the API as users and operators do (SCRUM-76, SCRUM-72). */
public class BikeStateSteps {

    private static final String DEPOT = "Depot";

    private final ApiSession api;
    private final FleetFixture fleet;
    private final JdbcTemplate jdbc;

    public BikeStateSteps(ApiSession api, FleetFixture fleet, JdbcTemplate jdbc) {
        this.api = api;
        this.fleet = fleet;
        this.jdbc = jdbc;
    }

    @Given("a bike in the state {string}")
    public void aBikeInTheState(String state) {
        switch (state) {
            case "MAINTENANCE" -> fleet.registerBike(DEPOT, "E_BIKE", "SHORT");
            case "AVAILABLE" -> fleet.availableBike(DEPOT);
            case "IN_USE" -> {
                fleet.availableBike(DEPOT);
                fleet.startMyRide();
            }
            case "RESERVED" -> {
                fleet.availableBike(DEPOT);
                Instant start = fleet.now().truncatedTo(ChronoUnit.MINUTES).plus(Duration.ofMinutes(10));
                api.token(fleet.myToken());
                api.send("POST", "/api/reservations", Map.of("bikeId", fleet.bike(), "start", start.toString(),
                    "end", start.plus(Duration.ofHours(1)).toString()));
                assertThat(api.status()).isEqualTo(201);
            }
            case "RETIRED" -> {
                // Retiring is SCRUM-72; until then the state is set directly.
                fleet.registerBike(DEPOT, "E_BIKE", "SHORT");
                jdbc.update("UPDATE bikes SET state = 'RETIRED', terminal_id = NULL WHERE id = ?", fleet.bike());
            }
            default -> throw new IllegalArgumentException("unknown bike state " + state);
        }
        assertThat(fleet.bikeAsOperator(fleet.bike()).get("state").asString()).isEqualTo(state);
    }
}
