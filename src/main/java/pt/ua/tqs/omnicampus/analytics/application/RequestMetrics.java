package pt.ua.tqs.omnicampus.analytics.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.function.Predicate;

import org.springframework.stereotype.Component;

/**
 * The API requests of the last day, as the platform answered them (SCRUM-85, BR-34): the route, the status and the
 * time taken. Kept in memory on this instance; older requests are forgotten as new ones arrive.
 */
@Component
public class RequestMetrics {

    static final Duration KEPT = Duration.ofDays(1);
    /** A bound on memory far above the campus load (a few requests per second). */
    static final int MAX_SAMPLES = 500_000;

    private final Clock clock;
    private final Deque<Sample> samples = new ConcurrentLinkedDeque<>();

    public RequestMetrics(Clock clock) {
        this.clock = clock;
    }

    /** What the figures of a window are: requests, p50 and p95 in milliseconds, and the share of 5xx in percent. */
    public record WindowSummary(long requests, Long p50Ms, Long p95Ms, BigDecimal errorRatePercent) {
    }

    private record Sample(Instant at, String route, int status, long millis) {
    }

    public void record(String route, int status, Duration duration) {
        Instant now = clock.instant();
        samples.addLast(new Sample(now, route, status, duration.toMillis()));
        Instant oldest = now.minus(KEPT);
        while (!samples.isEmpty() && (samples.peekFirst().at().isBefore(oldest) || samples.size() > MAX_SAMPLES)) {
            samples.pollFirst();
        }
    }

    /** The requests from {@code window} ago to now, both ends included. */
    public WindowSummary summary(Duration window) {
        List<Sample> in = within(window, sample -> true);
        if (in.isEmpty()) {
            return new WindowSummary(0, null, null, null);
        }
        List<Long> millis = in.stream().map(Sample::millis).sorted().toList();
        long errors = in.stream().filter(sample -> sample.status() >= 500).count();
        BigDecimal rate = BigDecimal.valueOf(errors * 100L).divide(BigDecimal.valueOf(in.size()), 2, RoundingMode.HALF_UP);
        return new WindowSummary(in.size(), Percentiles.of(millis, 50), Percentiles.of(millis, 95), rate);
    }

    /** The p95 of one route ("POST /api/reservations") in the window, or null without requests. */
    public Long p95Ms(String route, Duration window) {
        return Percentiles.of(within(window, sample -> sample.route().equals(route)).stream().map(Sample::millis)
            .sorted().toList(), 95);
    }

    /** The requests kept. */
    public int size() {
        return samples.size();
    }

    private List<Sample> within(Duration window, Predicate<Sample> filter) {
        Instant since = clock.instant().minus(window);
        return samples.stream().filter(sample -> !sample.at().isBefore(since)).filter(filter).toList();
    }
}
