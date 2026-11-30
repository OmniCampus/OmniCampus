package pt.ua.tqs.omnicampus.payments.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;

/** BR-19: overtime on a short ride is fined an amount per started block of minutes, capped per ride. */
public final class OvertimeFine {

    private OvertimeFine() {
    }

    /**
     * The fine for {@code overtimeMinutes} of overtime, in EUR with two decimals: {@code perBlock} for each started
     * {@code block}, at most {@code cap}. No overtime, no fine (0.00).
     */
    public static BigDecimal amount(long overtimeMinutes, BigDecimal perBlock, Duration block, BigDecimal cap) {
        if (overtimeMinutes <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        long blockMinutes = block.toMinutes();
        long blocks = (overtimeMinutes + blockMinutes - 1) / blockMinutes;
        return perBlock.multiply(BigDecimal.valueOf(blocks)).min(cap).setScale(2, RoundingMode.HALF_UP);
    }
}
