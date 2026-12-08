package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.payments.application.FineRules;
import pt.ua.tqs.omnicampus.payments.domain.OvertimeFine;

class OvertimeFineTest {

    private final FineRules rules = new FineRules(new BigDecimal("0.50"), Duration.ofMinutes(15), new BigDecimal("10.00"),
        new BigDecimal("2.00"), 3, 2, Duration.ofDays(30));

    @ParameterizedTest(name = "{0} min of overtime -> {1} EUR")
    @DisplayName("Overtime is fined 0.50 EUR per started 15 minutes, capped at 10.00 EUR per ride (BR-19)")
    @CsvSource({"0, 0.00", "1, 0.50", "15, 0.50", "16, 1.00", "30, 1.00", "31, 1.50", "300, 10.00", "301, 10.00",
        "1000, 10.00"})
    void testOvertimeFine(long minutes, String amount) {
        assertThat(rules.overtimeAmount(minutes)).isEqualTo(new BigDecimal(amount));
    }

    @Test
    @DisplayName("The amounts are rules of the client, not constants (BR-33)")
    void testConfigurable() {
        assertThat(OvertimeFine.amount(25, new BigDecimal("1.00"), Duration.ofMinutes(10), new BigDecimal("2.50")))
            .isEqualTo(new BigDecimal("2.50"));
        assertThat(OvertimeFine.amount(25, new BigDecimal("1.00"), Duration.ofMinutes(10), new BigDecimal("5.00")))
            .isEqualTo(new BigDecimal("3.00"));
    }

    @Test
    @DisplayName("A ride returned early has no overtime fine")
    void testNoNegativeFine() {
        assertThat(rules.overtimeAmount(-5)).isEqualTo(new BigDecimal("0.00"));
    }
}
