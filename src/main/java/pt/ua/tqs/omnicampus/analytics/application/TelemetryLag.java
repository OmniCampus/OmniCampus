package pt.ua.tqs.omnicampus.analytics.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;

import org.springframework.stereotype.Component;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

/**
 * The lag between a reading's timestamp and the update of the bike's state (SCRUM-85, SLO5). Each lag goes to the
 * {@code omnicampus.telemetry.lag} timer, for scraping, and is kept for a day for the client backoffice.
 */
@Component
public class TelemetryLag {

    private final Clock clock;
    private final Timer timer;
    private final Deque<Sample> samples = new ConcurrentLinkedDeque<>();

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

    private record Sample(Instant at, long millis) {
    }

    /** A reading taken at {@code readingTime} was applied now; a bike clock ahead of ours counts as no lag. */
    public void record(Instant readingTime) {
        Instant now = clock.instant();
        Duration lag = Duration.between(readingTime, now);
        if (lag.isNegative()) {
            lag = Duration.ZERO;
        }
        timer.record(lag);
        samples.addLast(new Sample(now, lag.toMillis()));
        Instant oldest = now.minus(RequestMetrics.KEPT);
        while (!samples.isEmpty() && (samples.peekFirst().at().isBefore(oldest)
            || samples.size() > RequestMetrics.MAX_SAMPLES)) {
            samples.pollFirst();
        }
    }

    public LagSummary summary(Duration window) {
        Instant since = clock.instant().minus(window);
        List<Long> millis = samples.stream().filter(sample -> !sample.at().isBefore(since)).map(Sample::millis)
            .sorted().toList();
        if (millis.isEmpty()) {
            return new LagSummary(0, null, null, null);
        }
        return new LagSummary(millis.size(), Percentiles.of(millis, 50), Percentiles.of(millis, 95), millis.getLast());
    }
}
