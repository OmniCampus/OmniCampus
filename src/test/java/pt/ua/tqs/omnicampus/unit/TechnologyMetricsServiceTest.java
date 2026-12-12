package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import pt.ua.tqs.omnicampus.analytics.api.TechnologyMetricsResponse;
import pt.ua.tqs.omnicampus.analytics.api.TechnologyMetricsResponse.SloStatus;
import pt.ua.tqs.omnicampus.analytics.application.RequestMetrics;
import pt.ua.tqs.omnicampus.analytics.application.SloTargets;
import pt.ua.tqs.omnicampus.analytics.application.TechnologyMetricsService;
import pt.ua.tqs.omnicampus.analytics.application.TelemetryLag;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.service.AvailabilityRules;

/** SCRUM-85, BR-34: the figures of the last hour checked against the SLOs of the Product Specification. */
class TechnologyMetricsServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");

    private final MutableClock clock = new MutableClock();
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final RequestMetrics requests = new RequestMetrics(clock);
    private final TelemetryLag lag = new TelemetryLag(clock, registry);
    private final BikeRepository bikes = mock(BikeRepository.class);
    private final TechnologyMetricsService service = new TechnologyMetricsService(requests, lag, bikes,
        new AvailabilityRules(Duration.ofMinutes(5), 20),
        new SloTargets(Duration.ofMillis(500), Duration.ofMillis(300), 1.0, Duration.ofSeconds(5)), clock, registry);

    @BeforeEach
    void setUp() {
        clock.set(NOW);
    }

    private SloStatus slo(String id) {
        return service.metrics().slos().stream().filter(slo -> slo.id().equals(id)).findFirst().orElseThrow();
    }

    @ParameterizedTest(name = "p95 {0} ms -> SLO1 met: {1}")
    @DisplayName("SLO1: the p95 of reserving is below 500 ms")
    @CsvSource({"499, true", "500, false"})
    void testReserveSlo(long millis, boolean met) {
        requests.record("POST /api/reservations", 201, Duration.ofMillis(millis));

        assertThat(slo("SLO1").value()).isEqualTo(millis);
        assertThat(slo("SLO1").met()).isEqualTo(met);
    }

    @ParameterizedTest(name = "p95 {0} ms -> SLO2 met: {1}")
    @DisplayName("SLO2: the p95 of the terminal map is below 300 ms")
    @CsvSource({"299, true", "300, false"})
    void testMapSlo(long millis, boolean met) {
        requests.record("GET /api/terminals", 200, Duration.ofMillis(millis));

        assertThat(slo("SLO2").met()).isEqualTo(met);
    }

    @ParameterizedTest(name = "{0} errors in 200 -> SLO3 met: {1}")
    @DisplayName("SLO3: the share of 5xx is below 1 %")
    @CsvSource({"1, true", "2, false"})
    void testErrorSlo(int errors, boolean met) {
        for (int i = 0; i < 200; i++) {
            requests.record("GET /api/terminals", i < errors ? 500 : 200, Duration.ofMillis(5));
        }

        assertThat(slo("SLO3").met()).isEqualTo(met);
    }

    @ParameterizedTest(name = "{0} errors in {1} -> SLO3 met: {2}")
    @DisplayName("SLO3 is judged from the counts: a share just below 1 % that rounds to 1.00 % still meets it")
    @CsvSource({"2, 201, true", "3, 301, true", "3, 300, false", "4, 399, false"})
    void testErrorSloIsNotRounded(int errors, int total, boolean met) {
        for (int i = 0; i < total; i++) {
            requests.record("GET /api/terminals", i < errors ? 500 : 200, Duration.ofMillis(5));
        }

        assertThat(slo("SLO3").met()).isEqualTo(met);
    }

    @Test
    @DisplayName("Each SLO says how many requests or readings it was computed from")
    void testSamples() {
        requests.record("POST /api/reservations", 201, Duration.ofMillis(5));
        requests.record("GET /api/terminals", 200, Duration.ofMillis(5));
        requests.record("GET /api/terminals", 200, Duration.ofMillis(5));
        lag.record(NOW);

        assertThat(service.metrics().slos()).extracting(SloStatus::id, SloStatus::samples).containsExactly(
            tuple("SLO1", 1L), tuple("SLO2", 2L), tuple("SLO3", 3L), tuple("SLO5", 1L));
    }

    @ParameterizedTest(name = "lag {0} ms -> SLO5 met: {1}")
    @DisplayName("SLO5: the p95 of the telemetry lag is below 5 seconds")
    @CsvSource({"4999, true", "5000, false"})
    void testLagSlo(long millis, boolean met) {
        lag.record(NOW.minusMillis(millis));

        assertThat(slo("SLO5").met()).isEqualTo(met);
    }

    @Test
    @DisplayName("Without data in the last hour an SLO is neither met nor missed")
    void testNoData() {
        assertThat(service.metrics().slos()).extracting(SloStatus::id).containsExactly("SLO1", "SLO2", "SLO3", "SLO5");
        assertThat(service.metrics().slos()).allSatisfy(slo -> {
            assertThat(slo.value()).isNull();
            assertThat(slo.met()).isNull();
        });
    }

    @Test
    @DisplayName("Bikes with stale telemetry are those not heard from within the telemetry max age of BR-04")
    void testStaleBikes() {
        when(bikes.countStaleTelemetry(NOW.minus(Duration.ofMinutes(5)))).thenReturn(3L);

        TechnologyMetricsResponse metrics = service.metrics();

        assertThat(metrics.telemetry().staleBikes()).isEqualTo(3);
        assertThat(metrics.telemetry().staleAfterMinutes()).isEqualTo(5);
        assertThat(registry.get("omnicampus.telemetry.stale.bikes").gauge().value()).isEqualTo(3.0);
    }

    @Test
    @DisplayName("The last hour and the last day are reported apart")
    void testWindows() {
        clock.set(NOW.minus(Duration.ofHours(3)));
        requests.record("GET /api/terminals", 200, Duration.ofMillis(5));
        clock.set(NOW);
        requests.record("GET /api/terminals", 200, Duration.ofMillis(5));

        TechnologyMetricsResponse metrics = service.metrics();

        assertThat(metrics.lastHour().requests()).isEqualTo(1);
        assertThat(metrics.lastDay().requests()).isEqualTo(2);
        assertThat(metrics.generatedAt()).isEqualTo(NOW);
    }
}
