package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.analytics.application.RecentSamples;

/** SCRUM-85: what is kept of the recorded samples, and that the count follows what is kept. */
class RecentSamplesTest {

    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");

    @Test
    @DisplayName("Beyond the cap the oldest samples go first")
    void testCap() {
        RecentSamples<Integer> samples = new RecentSamples<>(3);
        for (int i = 1; i <= 5; i++) {
            samples.add(NOW.plusSeconds(i), i);
        }

        assertThat(samples.since(NOW)).containsExactly(3, 4, 5);
        assertThat(samples.size()).isEqualTo(3);
    }

    @Test
    @DisplayName("A sample is kept for a day, and forgotten after it when another arrives")
    void testAge() {
        RecentSamples<String> samples = new RecentSamples<>(10);
        samples.add(NOW, "first");
        samples.add(NOW.plus(Duration.ofDays(1)), "a day later");
        assertThat(samples.size()).isEqualTo(2);

        samples.add(NOW.plus(Duration.ofDays(1)).plusMillis(1), "just after");

        assertThat(samples.since(Instant.MIN)).containsExactly("a day later", "just after");
        assertThat(samples.size()).isEqualTo(2);
    }

    @Test
    @DisplayName("Samples recorded by several threads never leave more than the cap, nor a count that differs")
    void testConcurrentAdds() throws Exception {
        RecentSamples<Integer> samples = new RecentSamples<>(100);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> writers = new ArrayList<>();
            for (int t = 0; t < 4; t++) {
                writers.add(pool.submit(() -> {
                    for (int i = 0; i < 5_000; i++) {
                        samples.add(NOW, i);
                    }
                }));
            }
            for (Future<?> writer : writers) {
                writer.get();
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(samples.since(NOW).count()).isEqualTo(100);
        assertThat(samples.size()).isEqualTo(100);
    }
}
