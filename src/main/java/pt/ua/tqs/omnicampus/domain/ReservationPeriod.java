package pt.ua.tqs.omnicampus.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** The period of a short reservation, checked against BR-06 when it is created. */
public record ReservationPeriod(Instant start, Instant end) {

    public static final String MAX_DURATION_EXCEEDED = "maximum duration exceeded";
    public static final String STARTS_IN_THE_PAST = "reservation cannot start in the past";

    /**
     * A period that ends after it starts, does not start before the current minute and lasts at most
     * {@code maxDuration} (BR-06). The current minute is allowed, so a start chosen as "now" a few seconds ago works.
     *
     * @throws IllegalArgumentException if the period does not end after it starts (invalid input, checked by the API)
     * @throws BusinessRuleViolationException if the period breaks BR-06
     */
    public static ReservationPeriod of(Instant start, Instant end, Instant now, Duration maxDuration) {
        if (start == null || end == null || !end.isAfter(start)) {
            throw new IllegalArgumentException("end must be after start");
        }
        if (start.isBefore(now.truncatedTo(ChronoUnit.MINUTES))) {
            throw new BusinessRuleViolationException(STARTS_IN_THE_PAST);
        }
        if (Duration.between(start, end).compareTo(maxDuration) > 0) {
            throw new BusinessRuleViolationException(MAX_DURATION_EXCEEDED);
        }
        return new ReservationPeriod(start, end);
    }
}
