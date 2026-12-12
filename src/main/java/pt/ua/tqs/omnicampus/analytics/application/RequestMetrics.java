package pt.ua.tqs.omnicampus.analytics.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.function.Predicate;

import org.springframework.stereotype.Component;

import pt.ua.tqs.omnicampus.analytics.domain.Percentiles;

/**
 * The API requests of the last day, as the platform answered them (SCRUM-85, BR-34): the route, the status and the
 * time taken. Kept in memory on this instance; older requests are forgotten as new ones arrive.
 */
@Component
public class RequestMetrics {

    /**
     * A bound on memory: a whole day at 5.7 requests a second. Beyond it the oldest requests go first, so the figures
     * of the last day would cover less than a day; those of the last hour hold up to 138 requests a second.
     */
    static final int MAX_SAMPLES = 500_000;

    private final Clock clock;
    private final RecentSamples<Sample> samples = new RecentSamples<>(MAX_SAMPLES);

    public RequestMetrics(Clock clock) {
        this.clock = clock;
    }

    /**
     * What the figures of a window are: requests, the ones answered with 5xx, p50 and p95 in milliseconds, and the share
     * of 5xx in percent, rounded for display only: an SLO is judged from the counts.
     */
    public record WindowSummary(long requests, long errors, Long p50Ms, Long p95Ms, BigDecimal errorRatePercent) {
    }

    private record Sample(String route, int status, long millis) {
    }

    public void record(String route, int status, Duration duration) {
        samples.add(clock.instant(), new Sample(route, status, duration.toMillis()));
    }

    /** The requests from {@code window} ago to now, both ends included. */
    public WindowSummary summary(Duration window) {
        List<Sample> in = within(window, sample -> true);
        if (in.isEmpty()) {
            return new WindowSummary(0, 0, null, null, null);
        }
        List<Long> millis = in.stream().map(Sample::millis).sorted().toList();
        long errors = in.stream().filter(sample -> sample.status() >= 500).count();
        BigDecimal rate = BigDecimal.valueOf(errors * 100L).divide(BigDecimal.valueOf(in.size()), 4, RoundingMode.HALF_UP);
        return new WindowSummary(in.size(), errors, Percentiles.of(millis, 50), Percentiles.of(millis, 95), rate);
    }

    /** The times of one route ("POST /api/reservations") in the window, in milliseconds, the shortest first. */
    public List<Long> millisOf(String route, Duration window) {
        return within(window, sample -> sample.route().equals(route)).stream().map(Sample::millis).sorted().toList();
    }

    /** The p95 of one route in the window, or null without requests. */
    public Long p95Ms(String route, Duration window) {
        return Percentiles.of(millisOf(route, window), 95);
    }

    /** The requests kept. */
    public int size() {
        return samples.size();
    }

    private List<Sample> within(Duration window, Predicate<Sample> filter) {
        return samples.since(clock.instant().minus(window)).filter(filter).toList();
    }
}
