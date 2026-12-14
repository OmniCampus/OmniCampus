package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.payments.application.FineRules;
import pt.ua.tqs.omnicampus.payments.domain.LateReturnFine;

class LateReturnFineTest {

    /** The instant a plan that ends on 30 March 2026 is due back, in UTC. */
    private static final Instant DUE = Instant.parse("2026-03-31T00:00:00Z");
    private static final BigDecimal DEPOSIT = new BigDecimal("50.00");

    private final FineRules rules = new FineRules(new BigDecimal("0.50"), Duration.ofMinutes(15), new BigDecimal("10.00"),
        new BigDecimal("2.00"), 30, Duration.ofDays(7));

    @ParameterizedTest(name = "{0} days late -> fine {1} EUR, refund {2} EUR")
    @DisplayName("A late plan return is fined 2.00 EUR per day, taken from the 50.00 EUR deposit and capped by it (BR-20)")
    @CsvSource({"0, 0.00, 50.00", "1, 2.00, 48.00", "10, 20.00, 30.00", "25, 50.00, 0.00", "40, 50.00, 0.00"})
    void testLateReturnFine(long days, String fine, String refund) {
        LateReturnFine charge = LateReturnFine.of(DUE, DUE.plus(Duration.ofDays(days)), rules.lateReturnPerDay(),
            DEPOSIT);

        assertThat(charge.days()).isEqualTo(days);
        assertThat(charge.fine()).isEqualByComparingTo(fine);
        assertThat(charge.refund()).isEqualByComparingTo(refund);
    }

    @Test
    @DisplayName("Day counting is exact: 23h59m late is not a day, 24h00m is one (BR-20)")
    void testDayBoundary() {
        LateReturnFine under = LateReturnFine.of(DUE, DUE.plus(Duration.ofHours(23)).plus(Duration.ofMinutes(59)),
            rules.lateReturnPerDay(), DEPOSIT);
        LateReturnFine exact = LateReturnFine.of(DUE, DUE.plus(Duration.ofHours(24)), rules.lateReturnPerDay(), DEPOSIT);

        assertThat(under.days()).isZero();
        assertThat(under.fine()).isEqualByComparingTo("0.00");
        assertThat(exact.days()).isEqualTo(1);
        assertThat(exact.fine()).isEqualByComparingTo("2.00");
    }

    @Test
    @DisplayName("A bike returned before its plan is due has no fine and gets the whole deposit back")
    void testReturnedOnTime() {
        LateReturnFine charge = LateReturnFine.of(DUE, DUE.minus(Duration.ofMinutes(1)), rules.lateReturnPerDay(),
            DEPOSIT);

        assertThat(charge.days()).isZero();
        assertThat(charge.fine()).isEqualByComparingTo("0.00");
        assertThat(charge.refund()).isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("The deposit and the fine per day are rules of the client, not constants (BR-33)")
    void testConfigurable() {
        LateReturnFine charge = LateReturnFine.of(DUE, DUE.plus(Duration.ofDays(4)), new BigDecimal("1.00"),
            new BigDecimal("2.50"));

        assertThat(charge.fine()).isEqualByComparingTo("2.50");
        assertThat(charge.refund()).isEqualByComparingTo("0.00");
    }
}
