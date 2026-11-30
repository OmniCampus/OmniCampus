package pt.ua.tqs.omnicampus.plans.domain;

import java.time.LocalDate;
import java.util.List;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;

/**
 * The client's academic calendar: the last day of each semester and of each academic year (BR-11), and how long a
 * monthly plan lasts, in days, the first day included.
 */
public record AcademicCalendar(int monthDays, List<LocalDate> semesterEnds, List<LocalDate> academicYearEnds) {

    public static final String NOT_SET = "the academic calendar is not set for this date";

    public AcademicCalendar {
        semesterEnds = List.copyOf(semesterEnds);
        academicYearEnds = List.copyOf(academicYearEnds);
    }

    /** The last day of a plan of this type that starts on {@code start}. */
    public LocalDate endOf(PlanType type, LocalDate start) {
        return switch (type) {
            case MONTH -> start.plusDays(monthDays - 1L);
            case SEMESTER -> firstOnOrAfter(semesterEnds, start);
            case YEAR -> firstOnOrAfter(academicYearEnds, start);
        };
    }

    private static LocalDate firstOnOrAfter(List<LocalDate> ends, LocalDate start) {
        return ends.stream().filter(end -> !end.isBefore(start)).min(LocalDate::compareTo)
            .orElseThrow(() -> new BusinessRuleViolationException(NOT_SET));
    }
}
