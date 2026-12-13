package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.Role;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-85. The client manager reads the metrics through the REST API; the readings come through the
 * telemetry port, as the MQTT adapter delivers them.
 */
public class TechnologyMetricsSteps {

    private static final String TERMINAL = "Metrics";

    private final ApiSession api;
    private final FleetFixture fleet;

    private JsonNode before;
    private String scrape;

    public TechnologyMetricsSteps(ApiSession api, FleetFixture fleet) {
        this.api = api;
        this.fleet = fleet;
    }

    @Given("the terminal map was loaded {int} times")
    public void theTerminalMapWasLoaded(int times) {
        api.token(fleet.myToken());
        for (int i = 0; i < times; i++) {
            api.send("GET", "/api/terminals", null);
            assertThat(api.status()).isEqualTo(200);
        }
    }

    @Given("I read the technology metrics")
    public void iReadTheTechnologyMetrics() {
        iOpenTheTechnologyMetrics();
        before = api.json();
    }

    @Given("a bike reported a reading taken {int} seconds earlier")
    public void aBikeReportedAReadingTakenEarlier(int seconds) {
        String bike = fleet.registerBike(TERMINAL, "E_BIKE", "SHORT");
        fleet.report(bike, FleetFixture.CHARGED, false, TERMINAL, fleet.now().minusSeconds(seconds));
    }

    @Given("a bike last reported {int} minutes ago")
    public void aBikeLastReported(int minutes) {
        String bike = fleet.registerBike(TERMINAL, "E_BIKE", "SHORT");
        fleet.report(bike, FleetFixture.CHARGED, false, TERMINAL, fleet.now().minus(Duration.ofMinutes(minutes)));
    }

    @When("I open the technology metrics")
    public void iOpenTheTechnologyMetrics() {
        api.token(fleet.tokenFor(fleet.newUser(Role.CLIENT_MANAGER, "Marta Pinho").getEmail(), Role.CLIENT_MANAGER));
        api.send("GET", "/api/kpis/technology", null);
        assertThat(api.status()).isEqualTo(200);
    }

    @Then("I see the p50 and p95 latency and the share of 5xx for the last hour and the last day")
    public void iSeeTheLatencyAndTheErrorRate() {
        for (String window : List.of("lastHour", "lastDay")) {
            JsonNode figures = api.json().get(window);
            assertThat(figures.get("requests").asLong()).as(window).isGreaterThanOrEqualTo(5);
            assertThat(figures.get("p50Ms").asLong()).isLessThanOrEqualTo(figures.get("p95Ms").asLong());
            assertThat(figures.get("errorRatePercent").asDouble()).isBetween(0.0, 100.0);
        }
    }

    @Then("the telemetry lag of the last hour is at least {int} seconds")
    public void theTelemetryLagIsAtLeast(int seconds) {
        JsonNode telemetry = api.json().get("telemetry");
        assertThat(telemetry.get("readingsLastHour").asLong())
            .isEqualTo(before.get("telemetry").get("readingsLastHour").asLong() + 2);
        assertThat(telemetry.get("lagMaxMs").asLong()).isGreaterThanOrEqualTo(seconds * 1000L);
    }

    @Then("one more bike has stale telemetry")
    public void oneMoreBikeHasStaleTelemetry() {
        assertThat(api.json().get("telemetry").get("staleBikes").asLong())
            .isEqualTo(before.get("telemetry").get("staleBikes").asLong() + 1);
    }

    @When("the metrics are scraped from the platform")
    public void theMetricsAreScraped() {
        api.token(null);
        scrape = api.send("GET", "/actuator/prometheus", null).body();
        assertThat(api.status()).isEqualTo(200);
    }

    @Then("they include the request latency, the telemetry lag and the bikes with stale telemetry")
    public void theyIncludeTheMetrics() {
        assertThat(scrape).contains("http_server_requests_seconds_bucket", "omnicampus_telemetry_lag_seconds",
            "omnicampus_telemetry_stale_bikes");
    }

    @Then("I see the SLOs with their targets")
    public void iSeeTheSlosWithTheirTargets(List<Map<String, String>> expected) {
        Map<String, String> targets = new HashMap<>();
        api.json().get("slos").forEach(slo -> targets.put(slo.get("id").asString(), slo.get("target").asString()));
        Map<String, String> wanted = new HashMap<>();
        expected.forEach(row -> wanted.put(row.get("id"), row.get("target")));
        assertThat(targets).containsExactlyInAnyOrderEntriesOf(wanted);
    }

    @Then("the SLO2 figure is the p95 of the terminal map, and says whether it is met")
    public void theSlo2FigureIsThePOfTheTerminalMap() {
        JsonNode slo2 = null;
        for (JsonNode slo : api.json().get("slos")) {
            if ("SLO2".equals(slo.get("id").asString())) {
                slo2 = slo;
            }
        }
        assertThat(slo2).isNotNull();
        assertThat(slo2.get("value").isNumber()).isTrue();
        assertThat(slo2.get("met").asBoolean()).isEqualTo(slo2.get("value").asLong() < 300);
    }
}
