package pt.ua.tqs.omnicampus.payments.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;

/**
 * BR-20: a plan bike that comes back late is fined an amount per day, taken from the refundable deposit of the plan
 * and capped by it; the rest of the deposit is refunded.
 *
 * @param days whole days of delay, so 23h59m late is 0 days and 24h00m is 1
 * @param fine what the user owes, between 0.00 and the deposit
 * @param refund what is left of the deposit
 */
public record LateReturnFine(long days, BigDecimal fine, BigDecimal refund) {

    public static LateReturnFine of(Instant dueAt, Instant returnedAt, BigDecimal perDay, BigDecimal deposit) {
        long days = returnedAt.isAfter(dueAt) ? Duration.between(dueAt, returnedAt).toDays() : 0;
        BigDecimal fine = perDay.multiply(BigDecimal.valueOf(days)).min(deposit).setScale(2, RoundingMode.HALF_UP);
        return new LateReturnFine(days, fine, deposit.subtract(fine).setScale(2, RoundingMode.HALF_UP));
    }
}
