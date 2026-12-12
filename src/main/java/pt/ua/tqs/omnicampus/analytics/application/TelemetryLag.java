package pt.ua.tqs.omnicampus.analytics.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Component;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import pt.ua.tqs.omnicampus.analytics.domain.Percentiles;

/**
 * The lag between a reading's timestamp and the update of the bike's state (SCRUM-85, SLO5). Each lag goes to the
 * {@code omnicampus.telemetry.lag} timer, for scraping, and is kept for a day for the client backoffice.
 */
@Component
public class TelemetryLag {

    private final Clock clock;
    private final Timer timer;
    // In milliseconds. The cap holds the last hour, the only window read, up to 138 readings a second.
    private final RecentSamples<Long> samples = new RecentSamples<>(RequestMetrics.MAX_SAMPLES);

    public TelemetryLag(Clock clock, MeterRegistry registry) {
        this.clock = clock;
        this.timer = Timer.builder("omnicampus.telemetry.lag")
            .description("Lag between a telemetry reading's timestamp and the update of the bike's state (SLO5)")
            .publishPercentileHistogram()
            .register(registry);
    }

    /** The readings of a window: how many, the p50 and p95 of their lag and the largest one, in milliseconds. */
    public record LagSummary(long readings, Long p50Ms, Long p95Ms, Long maxMs) {
    }

    /** A reading taken at {@code readingTime} was applied now; a bike clock ahead of ours counts as no lag. */
    public void record(Instant readingTime) {
        Instant now = clock.instant();
        Duration lag = Duration.between(readingTime, now);
        if (lag.isNegative()) {
            lag = Duration.ZERO;
        }
        timer.record(lag);
        samples.add(now, lag.toMillis());
    }

    public LagSummary summary(Duration window) {
        List<Long> millis = samples.since(clock.instant().minus(window)).sorted().toList();
        if (millis.isEmpty()) {
            return new LagSummary(0, null, null, null);
        }
        return new LagSummary(millis.size(), Percentiles.of(millis, 50), Percentiles.of(millis, 95), millis.getLast());
    }
}
