package pt.ua.tqs.omnicampus.payments.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * How a damage fine is paid (SCRUM-60, BR-22): from what is left of a plan's deposit first, and the rest charged to
 * the user.
 */
public record DamageSplit(BigDecimal fromDeposit, BigDecimal charged) {

    public static DamageSplit of(BigDecimal price, BigDecimal depositLeft) {
        BigDecimal fromDeposit = price.min(depositLeft.max(BigDecimal.ZERO)).setScale(2, RoundingMode.HALF_UP);
        return new DamageSplit(fromDeposit, price.subtract(fromDeposit).setScale(2, RoundingMode.HALF_UP));
    }
}
