package pt.ua.tqs.omnicampus.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** The period of a short reservation, checked against BR-06 when it is created. */
public record ReservationPeriod(Instant start, Instant end) {

    public static final String MAX_DURATION_EXCEEDED = "maximum duration exceeded";
    public static final String STARTS_IN_THE_PAST = "reservation cannot start in the past";
    public static final String STARTS_TOO_FAR_AHEAD = "reservation starts too far ahead";

    /**
     * A period that ends after it starts, does not start before the current minute, starts at most {@code maxLeadTime}
     * from now and lasts at most {@code maxDuration} (BR-06). The current minute is allowed, so a start chosen as "now"
     * a few seconds ago works. The lead time stops a user from holding a bike for days before using it.
     *
     * @throws IllegalArgumentException if the period does not end after it starts (invalid input, checked by the API)
     * @throws BusinessRuleViolationException if the period breaks BR-06
     */
    public static ReservationPeriod of(Instant start, Instant end, Instant now, Duration maxDuration,
            Duration maxLeadTime) {
        if (start == null || end == null || !end.isAfter(start)) {
            throw new IllegalArgumentException("end must be after start");
        }
        if (start.isBefore(now.truncatedTo(ChronoUnit.MINUTES))) {
            throw new BusinessRuleViolationException(STARTS_IN_THE_PAST);
        }
        if (start.isAfter(now.plus(maxLeadTime))) {
            throw new BusinessRuleViolationException(STARTS_TOO_FAR_AHEAD);
        }
        if (Duration.between(start, end).compareTo(maxDuration) > 0) {
            throw new BusinessRuleViolationException(MAX_DURATION_EXCEEDED);
        }
        return new ReservationPeriod(start, end);
    }
}
