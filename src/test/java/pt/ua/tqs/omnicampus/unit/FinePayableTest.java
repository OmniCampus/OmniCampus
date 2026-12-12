package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.FineType;

/** SCRUM-61: which fines the dashboard offers to pay with the card (BR-20, BR-25). */
class FinePayableTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final BigDecimal AMOUNT = new BigDecimal("2.00");

    @ParameterizedTest(name = "{0}, paid {1} -> payable {2}")
    @DisplayName("An unpaid fine can be paid with the card, except a late return, which comes out of the deposit")
    @CsvSource({"OVERTIME, false, true", "OVERTIME, true, false", "NO_SHOW, false, true", "NO_SHOW, true, false",
        "LATE_RETURN, false, false", "DAMAGE, false, true", "DAMAGE, true, false"})
    void testPayableByCard(FineType type, boolean paid, boolean payable) {
        Fine fine = switch (type) {
            case OVERTIME -> Fine.overtime("f-1", "u-1", "r-1", 10, AMOUNT, NOW);
            case NO_SHOW -> Fine.noShow("f-1", "u-1", "res-1", 3, AMOUNT, NOW);
            case LATE_RETURN -> Fine.lateReturn("f-1", "u-1", "p-1", 1, AMOUNT, NOW);
            case DAMAGE -> Fine.damage("f-1", "u-1", "r-1", null, "WHEEL", AMOUNT, false, NOW);
        };
        if (paid) {
            fine.markPaid();
        }

        assertThat(fine.isPayableByCard()).isEqualTo(payable);
    }

    @Test
    @DisplayName("The payment endpoint refuses with the same rule: a paid fine and a late return, each with its message")
    void testRequirePayableByCard() {
        Fine paid = Fine.overtime("f-1", "u-1", "r-1", 10, AMOUNT, NOW);
        paid.markPaid();
        Fine lateReturn = Fine.lateReturn("f-2", "u-1", "p-1", 1, AMOUNT, NOW);

        assertThatThrownBy(paid::requirePayableByCard).isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage(Fine.ALREADY_PAID);
        assertThatThrownBy(lateReturn::requirePayableByCard).isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage(Fine.LATE_RETURN_FROM_DEPOSIT);
    }
}
