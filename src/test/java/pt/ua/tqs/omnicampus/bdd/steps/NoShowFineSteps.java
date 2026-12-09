package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;


import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;
import pt.ua.tqs.omnicampus.service.ReservationExpiryJob;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-59. Each miss reserves a bike until it expires as a no-show; the no-show check is the platform's own
 * timer, so the scenario moves the clock and runs the check once, as the timer would, then reads the result through
 * the API. A fine is paid through the payment endpoint (SCRUM-61, BR-25).
 */
public class NoShowFineSteps {

    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");
    private static final LocalTime SCENARIO_TIME = LocalTime.of(13, 0);

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;
    private final ReservationExpiryJob noShowCheck;
    private final PolicyService policy;

    public NoShowFineSteps(ApiSession api, FleetFixture fleet, MutableClock clock, ReservationExpiryJob noShowCheck,
                           PolicyService policy) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
        this.noShowCheck = noShowCheck;
        this.policy = policy;
    }

    @Before("@SCRUM-59")
    public void setTheClock() {
        clock.set(LocalDate.now(CAMPUS).atTime(SCENARIO_TIME).atZone(CAMPUS).toInstant());
    }

    @After("@SCRUM-59")
    public void resetTheClock() {
        clock.reset();
    }

    @Given("the no-show fine is {bigdecimal} EUR from the third no-show in {int} days, and the second warns")
    public void theNoShowFineIs(BigDecimal amount, int days) {
        assertThat(policy.noShowFine(3)).isEqualByComparingTo(amount);
        assertThat(policy.noShowFine(2)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(policy.noShowWarning(2)).isTrue();
        assertThat(policy.noShowWindow()).isEqualTo(Duration.ofDays(days));
    }

    @When("I miss {int} reservations in a row")
    public void iMissReservationsInARow(int count) {
        for (int i = 0; i < count; i++) {
            String reservation = reserveStartingSoon();
            clock.set(clock.instant().plus(Duration.ofMinutes(21)));
            noShowCheck.run();
            assertThat(reservation(reservation).get("status").asString())
                .as("the missed reservation expired as a no-show").isEqualTo("NO_SHOW");
        }
    }

    @When("I miss 1 reservation in a row")
    public void iMissOneReservation() {
        iMissReservationsInARow(1);
    }

    @When("I cancel {int} reservations before their start")
    public void iCancelReservationsBeforeTheirStart(int count) {
        for (int i = 0; i < count; i++) {
            String reservation = reserveStartingSoon();
            api.send("POST", "/api/reservations/" + reservation + "/cancel", null);
            assertThat(api.status()).as("reservation cancelled").isEqualTo(200);
            clock.set(clock.instant().plus(Duration.ofMinutes(31)));
        }
    }

    /** Pays every unpaid fine through the payment endpoint, so new reservations are not blocked (BR-23, BR-25). */
    @When("I pay my fines")
    public void iPayMyFines() {
        api.token(fleet.myToken());
        api.send("PUT", "/api/me/payment-card", Map.of("cardToken", "tok_visa"));
        assertThat(api.status()).as("card registered").isEqualTo(204);
        api.send("GET", "/api/fines", null);
        assertThat(api.status()).isEqualTo(200);
        for (JsonNode fine : api.json()) {
            if ("UNPAID".equals(fine.get("status").asString())) {
                api.send("POST", "/api/fines/" + fine.get("id").asString() + "/payment", null);
                assertThat(api.status()).as("fine paid").isEqualTo(200);
            }
        }
    }

    @Then("my no-show fine is {bigdecimal} EUR")
    public void myNoShowFineIs(BigDecimal amount) {
        List<JsonNode> fines = noShowFines();
        assertThat(fines).as("one no-show fine").hasSize(1);
        assertThat(fines.get(0).get("amount").decimalValue()).isEqualByComparingTo(amount);
    }

    @Then("my no-show fines are {int} of {bigdecimal} EUR")
    public void myNoShowFinesAre(int count, BigDecimal amount) {
        List<JsonNode> fines = noShowFines();
        assertThat(fines).as("no-show fines").hasSize(count);
        for (JsonNode fine : fines) {
            assertThat(fine.get("amount").decimalValue()).isEqualByComparingTo(amount);
        }
    }

    @Then("the user is warned about the no-shows")
    public void theUserIsWarned() {
        assertThat(standing().get("warned").asBoolean()).as("warned after the second no-show").isTrue();
    }

    @Then("the user is not warned about the no-shows")
    public void theUserIsNotWarned() {
        assertThat(standing().get("warned").asBoolean()).as("not warned").isFalse();
    }

    /** Reserves a new bike for the scenario's user, starting five minutes from the business clock. */
    private String reserveStartingSoon() {
        Instant start = clock.instant().truncatedTo(ChronoUnit.MINUTES).plus(Duration.ofMinutes(5));
        api.token(fleet.myToken());
        api.send("POST", "/api/reservations", Map.of("bikeId", fleet.availableBike("Library"), "start", start.toString(),
            "end", start.plus(Duration.ofMinutes(30)).toString()));
        assertThat(api.status()).as("reserved").isEqualTo(201);
        return api.json().get("id").asString();
    }

    private JsonNode reservation(String id) {
        api.token(fleet.myToken());
        api.send("GET", "/api/reservations", null);
        assertThat(api.status()).isEqualTo(200);
        for (JsonNode reservation : api.json()) {
            if (reservation.get("id").asString().equals(id)) {
                return reservation;
            }
        }
        throw new AssertionError("reservation " + id + " is not in the user's history");
    }

    private List<JsonNode> noShowFines() {
        api.token(fleet.myToken());
        api.send("GET", "/api/fines", null);
        assertThat(api.status()).as("fines listed").isEqualTo(200);
        return api.json().valueStream().filter(fine -> fine.get("type").asString().equals("NO_SHOW")).toList();
    }

    private JsonNode standing() {
        api.token(fleet.myToken());
        api.send("GET", "/api/fines/no-shows", null);
        assertThat(api.status()).isEqualTo(200);
        return api.json();
    }
}
