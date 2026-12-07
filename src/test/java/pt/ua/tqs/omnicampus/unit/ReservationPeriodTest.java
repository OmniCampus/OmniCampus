package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.ReservationPeriod;

class ReservationPeriodTest {

    private static final Instant NOW = Instant.parse("2026-11-26T13:00:30Z");
    private static final Instant START = Instant.parse("2026-11-26T14:00:00Z");
    private static final Duration MAX = Duration.ofMinutes(120);
    private static final Duration LEAD = Duration.ofHours(24);

    @ParameterizedTest(name = "{0} minutes -> allowed={1}")
    @DisplayName("A reservation lasts at most the maximum duration (BR-06)")
    @CsvSource({"1, true", "90, true", "119, true", "120, true", "121, false", "180, false"})
    void testMaximumDuration(long minutes, boolean allowed) {
        Instant end = START.plus(Duration.ofMinutes(minutes));

        if (allowed) {
            assertThat(ReservationPeriod.of(START, end, NOW, MAX, LEAD)).isEqualTo(new ReservationPeriod(START, end));
        } else {
            assertThatThrownBy(() -> ReservationPeriod.of(START, end, NOW, MAX, LEAD))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("maximum duration exceeded");
        }
    }

    @ParameterizedTest(name = "start {0} with the clock at 13:00:30 -> allowed={1}")
    @DisplayName("A reservation cannot start before the current minute (BR-06)")
    @CsvSource({
        "2026-11-26T13:00:00Z, true", "2026-11-26T13:00:59Z, true", "2026-11-26T13:30:00Z, true",
        "2026-11-26T12:59:59Z, false", "2026-11-26T12:00:00Z, false"
    })
    void testNotInThePast(Instant start, boolean allowed) {
        Instant end = start.plus(Duration.ofMinutes(30));

        if (allowed) {
            assertThat(ReservationPeriod.of(start, end, NOW, MAX, LEAD).start()).isEqualTo(start);
        } else {
            assertThatThrownBy(() -> ReservationPeriod.of(start, end, NOW, MAX, LEAD))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("reservation cannot start in the past");
        }
    }

    @ParameterizedTest(name = "start {0} with the clock at 13:00:30 -> allowed={1}")
    @DisplayName("A reservation starts at most the maximum lead time ahead (BR-06)")
    @CsvSource({
        "2026-11-27T13:00:29Z, true", "2026-11-27T13:00:30Z, true",
        "2026-11-27T13:00:31Z, false", "2026-11-28T09:00:00Z, false"
    })
    void testMaximumLeadTime(Instant start, boolean allowed) {
        Instant end = start.plus(Duration.ofMinutes(30));

        if (allowed) {
            assertThat(ReservationPeriod.of(start, end, NOW, MAX, LEAD).start()).isEqualTo(start);
        } else {
            assertThatThrownBy(() -> ReservationPeriod.of(start, end, NOW, MAX, LEAD))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("reservation starts too far ahead");
        }
    }

    @Test
    @DisplayName("A start in the past is reported before a long duration")
    void testPastBeforeDuration() {
        Instant past = NOW.minus(Duration.ofHours(1));

        assertThatThrownBy(() -> ReservationPeriod.of(past, past.plus(Duration.ofHours(5)), NOW, MAX, LEAD))
            .hasMessage("reservation cannot start in the past");
    }

    @Test
    @DisplayName("The end must be after the start")
    void testEndAfterStart() {
        assertThatThrownBy(() -> ReservationPeriod.of(START, START, NOW, MAX, LEAD))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("end must be after start");
        assertThatThrownBy(() -> ReservationPeriod.of(START, START.minusSeconds(1), NOW, MAX, LEAD))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ReservationPeriod.of(null, START, NOW, MAX, LEAD)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ReservationPeriod.of(START, null, NOW, MAX, LEAD)).isInstanceOf(IllegalArgumentException.class);
    }
}
