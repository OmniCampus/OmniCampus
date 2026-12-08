package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.payments.application.FineRules;

/** BR-21: the third no-show within 30 days, and each one after it, is fined; the second already warns. */
class NoShowFineTest {

    private static final FineRules RULES = new FineRules(new BigDecimal("0.50"), Duration.ofMinutes(15),
        new BigDecimal("10.00"), new BigDecimal("2.00"), 3, 2, Duration.ofDays(30));

    @ParameterizedTest(name = "{0} no-shows in the window are fined {1} EUR")
    @DisplayName("No fine before the third no-show; the third and each one after are fined 2.00 EUR (BR-21)")
    @CsvSource({"0,0.00", "1,0.00", "2,0.00", "3,2.00", "4,2.00", "5,2.00"})
    void testNoShowFine(long noShowsInWindow, BigDecimal amount) {
        assertThat(RULES.noShowFine(noShowsInWindow)).isEqualByComparingTo(amount);
    }

    @Test
    @DisplayName("The user is warned from the second no-show in the window on (BR-21)")
    void testWarnedFromTheSecond() {
        assertThat(RULES.noShowWarning(0)).isFalse();
        assertThat(RULES.noShowWarning(1)).isFalse();
        assertThat(RULES.noShowWarning(2)).isTrue();
        assertThat(RULES.noShowWarning(3)).isTrue();
    }
}
