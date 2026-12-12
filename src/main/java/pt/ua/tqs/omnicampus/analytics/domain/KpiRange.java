package pt.ua.tqs.omnicampus.analytics.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;

import pt.ua.tqs.omnicampus.domain.InvalidRequestException;

/** The days a KPI query covers (SCRUM-83): from and to included, in the campus time zone. */
public record KpiRange(LocalDate from, LocalDate to) {

    public static final String INVALID = "the range must start on or before its end";
    public static final String TOO_LONG = "the range must be at most %d days";

    /** A range of at most {@code maxDays} days, from on or before to. */
    public static KpiRange of(LocalDate from, LocalDate to, int maxDays) {
        if (from.isAfter(to)) {
            throw new InvalidRequestException(INVALID);
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > maxDays) {
            throw new InvalidRequestException(TOO_LONG.formatted(maxDays));
        }
        return new KpiRange(from, to);
    }

    public List<LocalDate> days() {
        return from.datesUntil(to.plusDays(1)).toList();
    }

    public Instant start(ZoneId zone) {
        return from.atStartOfDay(zone).toInstant();
    }

    public Instant end(ZoneId zone) {
        return to.plusDays(1).atStartOfDay(zone).toInstant();
    }
}
