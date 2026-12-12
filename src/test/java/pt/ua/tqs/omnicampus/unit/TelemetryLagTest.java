package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import pt.ua.tqs.omnicampus.analytics.application.TelemetryLag;
import pt.ua.tqs.omnicampus.analytics.application.TelemetryLag.LagSummary;
import pt.ua.tqs.omnicampus.integration.MutableClock;

/** SCRUM-85, SLO5: the lag between a reading's timestamp and the update of the bike's state. */
class TelemetryLagTest {

    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");

    private final MutableClock clock = new MutableClock();
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final TelemetryLag lag = new TelemetryLag(clock, registry);

    @BeforeEach
    void setUp() {
        clock.set(NOW);
    }

    @Test
    @DisplayName("The lag of the last hour has its percentiles and its maximum, in milliseconds")
    void testSummary() {
        for (long ms : new long[] {100, 200, 300, 4000}) {
            lag.record(NOW.minusMillis(ms));
        }

        LagSummary hour = lag.summary(Duration.ofHours(1));

        assertThat(hour.readings()).isEqualTo(4);
        assertThat(hour.p50Ms()).isEqualTo(200);
        assertThat(hour.p95Ms()).isEqualTo(4000);
        assertThat(hour.maxMs()).isEqualTo(4000);
    }

    @Test
    @DisplayName("A reading from a bike whose clock is ahead has no lag, not a negative one")
    void testClockAhead() {
        lag.record(NOW.plusSeconds(30));

        assertThat(lag.summary(Duration.ofHours(1)).maxMs()).isZero();
    }

    @Test
    @DisplayName("Each lag also goes to the omnicampus.telemetry.lag timer, for scraping")
    void testTimer() {
        lag.record(NOW.minusMillis(1500));

        assertThat(registry.get("omnicampus.telemetry.lag").timer().count()).isEqualTo(1);
        assertThat(registry.get("omnicampus.telemetry.lag").timer().max(TimeUnit.MILLISECONDS)).isEqualTo(1500);
    }

    @Test
    @DisplayName("With no reading in the window there is no lag")
    void testEmpty() {
        LagSummary hour = lag.summary(Duration.ofHours(1));

        assertThat(hour.readings()).isZero();
        assertThat(hour.p95Ms()).isNull();
        assertThat(hour.maxMs()).isNull();
    }
}
