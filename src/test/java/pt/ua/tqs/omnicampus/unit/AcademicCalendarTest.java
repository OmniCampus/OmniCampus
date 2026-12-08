package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.plans.application.PlanRules;
import pt.ua.tqs.omnicampus.plans.domain.AcademicCalendar;
import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;

class AcademicCalendarTest {

    private final PlanRules rules = new PlanRules(ZoneId.of("Europe/Lisbon"), 30, new BigDecimal("15.00"),
        new BigDecimal("60.00"), new BigDecimal("100.00"), new BigDecimal("50.00"), Duration.ofHours(48),
        Duration.ofMinutes(1), List.of(LocalDate.parse("2027-02-05"), LocalDate.parse("2027-07-31")),
        List.of(LocalDate.parse("2027-07-31")));
    private final AcademicCalendar calendar = rules.calendar();

    @ParameterizedTest(name = "{0} from {1} -> until the end of {2}")
    @DisplayName("A plan lasts 30 days, or until the end of the current semester or academic year (BR-11)")
    @CsvSource({
        "MONTH, 2026-11-20, 2026-12-19",
        "SEMESTER, 2026-11-20, 2027-02-05",
        "YEAR, 2026-11-20, 2027-07-31",
        "SEMESTER, 2027-02-05, 2027-02-05",
        "SEMESTER, 2027-02-06, 2027-07-31",
        "MONTH, 2027-07-20, 2027-08-18"
    })
    void testEndDate(PlanType type, LocalDate start, LocalDate end) {
        assertThat(calendar.endOf(type, start)).isEqualTo(end);
    }

    @Test
    @DisplayName("A date after the last semester of the calendar is refused until the client sets the next one")
    void testCalendarNotSet() {
        assertThatThrownBy(() -> calendar.endOf(PlanType.YEAR, LocalDate.parse("2027-08-01")))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("the academic calendar is not set for this date");
    }

    @ParameterizedTest(name = "{0} -> {1} EUR")
    @DisplayName("Plan prices are 15.00, 60.00 and 100.00 EUR (BR-11)")
    @CsvSource({"MONTH, 15.00", "SEMESTER, 60.00", "YEAR, 100.00"})
    void testPrices(PlanType type, String price) {
        assertThat(rules.priceOf(type)).isEqualTo(new BigDecimal(price));
    }

    @Test
    @DisplayName("A plan subscribed today is ACTIVE until the end of its last day, with its price and bike")
    void testSubscribe() {
        Instant now = Instant.parse("2026-11-20T10:00:00Z");
        RentalPlan plan = RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.SEMESTER, LocalDate.parse("2026-11-20"),
            calendar, rules.priceOf(PlanType.SEMESTER), rules.deposit(), Duration.ofHours(48), now);

        assertThat(plan.getStatus()).isEqualTo(PlanStatus.PENDING_PAYMENT);
        assertThat(plan.getEndDate()).isEqualTo(LocalDate.parse("2027-02-05"));
        assertThat(plan.getPrice()).isEqualTo(new BigDecimal("60.00"));
        assertThat(plan.getBikeId()).isEqualTo("b-1");
        assertThat(plan.getUserId()).isEqualTo("u-1");
        assertThat(plan.getId()).isEqualTo("p-1");
        assertThat(plan.getCreatedAt()).isEqualTo(now);
        assertThat(plan.getStartDate()).isEqualTo(LocalDate.parse("2026-11-20"));
    }

    @Test
    @DisplayName("An empty calendar in the configuration is an empty list")
    void testEmptyCalendar() {
        PlanRules empty = new PlanRules(ZoneId.of("UTC"), 30, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE,
            BigDecimal.ONE, Duration.ofHours(48), Duration.ofMinutes(1), null, null);
        assertThat(empty.semesterEnds()).isEmpty();
        assertThat(empty.academicYearEnds()).isEmpty();
    }
}
