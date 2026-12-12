package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.analytics.application.RequestMetrics;
import pt.ua.tqs.omnicampus.analytics.application.RequestMetrics.WindowSummary;
import pt.ua.tqs.omnicampus.integration.MutableClock;

/** SCRUM-85, BR-34: latency percentiles and the share of 5xx, computed from the requests recorded in a window. */
class RequestMetricsTest {

    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    private static final Duration HOUR = Duration.ofHours(1);

    private final MutableClock clock = new MutableClock();
    private final RequestMetrics metrics = new RequestMetrics(clock);

    @BeforeEach
    void setUp() {
        clock.set(NOW);
    }

    private void recordAt(Instant at, String route, int status, long millis) {
        clock.set(at);
        metrics.record(route, status, Duration.ofMillis(millis));
        clock.set(NOW);
    }

    @Test
    @DisplayName("p50 and p95 are nearest-rank percentiles: of 1 to 20 ms they are 10 ms and 19 ms")
    void testPercentiles() {
        for (int ms = 20; ms >= 1; ms--) {
            metrics.record("GET /api/terminals", 200, Duration.ofMillis(ms));
        }

        WindowSummary hour = metrics.summary(HOUR);

        assertThat(hour.requests()).isEqualTo(20);
        assertThat(hour.p50Ms()).isEqualTo(10);
        assertThat(hour.p95Ms()).isEqualTo(19);
    }

    @Test
    @DisplayName("One request is its own p50 and p95")
    void testOneRequest() {
        metrics.record("GET /api/terminals", 200, Duration.ofMillis(42));

        assertThat(metrics.summary(HOUR).p50Ms()).isEqualTo(42);
        assertThat(metrics.summary(HOUR).p95Ms()).isEqualTo(42);
    }

    @ParameterizedTest(name = "{0} ago -> in the last hour: {1}, in the last day: {2}")
    @DisplayName("A request is in a window from its start to now, both ends included")
    @CsvSource({
        "PT0S, true, true",
        "PT1H, true, true",
        "PT1H0.001S, false, true",
        "PT24H, false, true",
        "PT24H0.001S, false, false"
    })
    void testWindow(Duration ago, boolean inHour, boolean inDay) {
        recordAt(NOW.minus(ago), "GET /api/terminals", 200, 5);

        assertThat(metrics.summary(HOUR).requests()).isEqualTo(inHour ? 1 : 0);
        assertThat(metrics.summary(Duration.ofDays(1)).requests()).isEqualTo(inDay ? 1 : 0);
    }

    @Test
    @DisplayName("The error rate is the share of 5xx responses: 4xx are the caller's errors, not the platform's")
    void testErrorRate() {
        int[] statuses = {200, 201, 404, 409, 499, 500, 503, 200};
        for (int status : statuses) {
            metrics.record("POST /api/reservations", status, Duration.ofMillis(10));
        }

        assertThat(metrics.summary(HOUR).errorRatePercent()).isEqualByComparingTo(new BigDecimal("25.00"));
    }

    @Test
    @DisplayName("With no request in the window there are no percentiles and no error rate")
    void testEmpty() {
        WindowSummary hour = metrics.summary(HOUR);

        assertThat(hour.requests()).isZero();
        assertThat(hour.p50Ms()).isNull();
        assertThat(hour.p95Ms()).isNull();
        assertThat(hour.errorRatePercent()).isNull();
    }

    @Test
    @DisplayName("The p95 of one route counts only the requests of that route")
    void testRouteP95() {
        metrics.record("POST /api/reservations", 201, Duration.ofMillis(300));
        metrics.record("GET /api/terminals", 200, Duration.ofMillis(900));

        assertThat(metrics.p95Ms("POST /api/reservations", HOUR)).isEqualTo(300);
        assertThat(metrics.p95Ms("GET /api/rides", HOUR)).isNull();
    }

    @Test
    @DisplayName("Requests older than a day are forgotten when new ones are recorded")
    void testPruned() {
        recordAt(NOW.minus(Duration.ofDays(2)), "GET /api/terminals", 200, 5);
        metrics.record("GET /api/terminals", 200, Duration.ofMillis(5));

        assertThat(metrics.size()).isEqualTo(1);
    }
}
