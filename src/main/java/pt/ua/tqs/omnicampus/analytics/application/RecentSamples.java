package pt.ua.tqs.omnicampus.analytics.application;

import java.time.Duration;
import java.time.Instant;
import java.util.Deque;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/**
 * The samples of the last day, in memory and in the order they were recorded (SCRUM-85). Samples older than a day are
 * forgotten as new ones arrive, and so are the oldest ones beyond {@code maxSamples}. The samples are counted as they
 * come and go, because {@link ConcurrentLinkedDeque#size()} walks the whole queue.
 *
 * @param <T> what is recorded at each instant
 */
public final class RecentSamples<T> {

    static final Duration KEPT = Duration.ofDays(1);

    private record Sample<T>(Instant at, T value) {
    }

    private final int maxSamples;
    private final Deque<Sample<T>> samples = new ConcurrentLinkedDeque<>();
    private final AtomicInteger count = new AtomicInteger();

    public RecentSamples(int maxSamples) {
        this.maxSamples = maxSamples;
    }

    public void add(Instant now, T value) {
        samples.addLast(new Sample<>(now, value));
        count.incrementAndGet();
        Instant oldest = now.minus(KEPT);
        Sample<T> first = samples.peekFirst();
        while (first != null && (first.at().isBefore(oldest) || count.get() > maxSamples)) {
            // Two threads may see the same first sample; only the one that removes it counts it out.
            if (samples.removeFirstOccurrence(first)) {
                count.decrementAndGet();
            }
            first = samples.peekFirst();
        }
    }

    /** The values recorded from {@code since} on, that instant included. */
    public Stream<T> since(Instant since) {
        return samples.stream().filter(sample -> !sample.at().isBefore(since)).map(Sample::value);
    }

    public int size() {
        return count.get();
    }
}
