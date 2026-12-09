package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.payments.domain.NoShowFine;

/** BR-21: the third no-show within 30 days, and each one after it, is fined 2.00 EUR. */
class NoShowFineTest {

    private static final int FINE_FROM = 3;
    private static final BigDecimal AMOUNT = new BigDecimal("2.00");

    @ParameterizedTest(name = "{0} no-shows in the window are fined {1} EUR")
    @DisplayName("No fine before the third no-show; the third and each one after are fined 2.00 EUR (BR-21)")
    @CsvSource({"0,0.00", "1,0.00", "2,0.00", "3,2.00", "4,2.00", "5,2.00"})
    void testNoShowFine(long noShowsInWindow, BigDecimal amount) {
        assertThat(NoShowFine.amount(noShowsInWindow, FINE_FROM, AMOUNT)).isEqualByComparingTo(amount);
    }
}
