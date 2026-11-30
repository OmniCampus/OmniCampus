package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.domain.DockCharging;

class DockChargingTest {

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final Instant EARLIER = NOW.minus(Duration.ofMinutes(40));
    private static final Duration WINDOW = Duration.ofMinutes(60);

    @Test
    @DisplayName("The watch starts when a bike is docked, even if its battery did not rise")
    void testStartsWhenDocked() {
        assertThat(DockCharging.batteryRoseAt(null, 50, null, "t-1", 40, NOW)).isEqualTo(NOW);
        assertThat(DockCharging.batteryRoseAt("t-2", 50, EARLIER, "t-1", 40, NOW)).isEqualTo(NOW);
    }

    @ParameterizedTest(name = "battery {0}% -> {1}% at the same terminal: restarted={2}")
    @DisplayName("At the same terminal the watch restarts only when the battery rises or is full")
    @CsvSource({"50, 51, true", "50, 50, false", "50, 49, false", "100, 100, true", "99, 100, true"})
    void testRestartsWhenBatteryRises(int before, int after, boolean restarted) {
        Instant roseAt = DockCharging.batteryRoseAt("t-1", before, EARLIER, "t-1", after, NOW);

        assertThat(roseAt).isEqualTo(restarted ? NOW : EARLIER);
    }

    @Test
    @DisplayName("The first reading of a bike, or one with no watch yet, starts the watch")
    void testFirstReading() {
        assertThat(DockCharging.batteryRoseAt("t-1", null, null, "t-1", 30, NOW)).isEqualTo(NOW);
        assertThat(DockCharging.batteryRoseAt("t-1", 50, null, "t-1", 50, NOW)).isEqualTo(NOW);
    }

    @Test
    @DisplayName("A bike away from a terminal is not watched")
    void testAwayNotWatched() {
        assertThat(DockCharging.batteryRoseAt("t-1", 50, EARLIER, null, 60, NOW)).isNull();
    }

    @ParameterizedTest(name = "battery flat for {0} s -> not charging={1}")
    @DisplayName("A dock is flagged as not charging after 60 minutes without a rise below 100 % (BR-10)")
    @CsvSource({"3599, false", "3600, true", "3601, true"})
    void testNotChargingAfterSixtyMinutes(long flatSeconds, boolean flagged) {
        assertThat(DockCharging.isNotCharging(true, 50, NOW.minusSeconds(flatSeconds), NOW, WINDOW)).isEqualTo(flagged);
    }

    @ParameterizedTest(name = "docked={0}, battery={1} -> not charging={2}")
    @DisplayName("Only a docked bike below 100 % with a known battery can flag its dock")
    @CsvSource({"true, 99, true", "true, 100, false", "false, 50, false", "true, , false"})
    void testOnlyDockedBelowFull(boolean docked, Integer battery, boolean flagged) {
        assertThat(DockCharging.isNotCharging(docked, battery, NOW.minus(Duration.ofHours(2)), NOW, WINDOW))
            .isEqualTo(flagged);
    }

    @Test
    @DisplayName("A bike that was never watched does not flag its dock")
    void testNeverWatched() {
        assertThat(DockCharging.isNotCharging(true, 50, null, NOW, WINDOW)).isFalse();
    }
}
