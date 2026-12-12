package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.Availability;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.FineRow;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.Fines;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.Fleet;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.PlanSpan;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.Repairs;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.RideSpan;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.TicketSpan;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.Utilization;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.Uses;
import pt.ua.tqs.omnicampus.analytics.domain.KpiRange;
import pt.ua.tqs.omnicampus.domain.InvalidRequestException;

/** SCRUM-83, BR-34: the KPIs computed from the recorded rides, plans, tickets and fines of a date range. */
class BusinessKpisTest {

    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 14);
    private static final KpiRange ONE_DAY = KpiRange.of(DAY, DAY, 92);
    private static final Instant LATER = at(DAY.plusDays(5), 12, 0);

    private static Instant at(LocalDate date, int hour, int minute) {
        return LocalDateTime.of(date, LocalTime.of(hour, minute)).atZone(CAMPUS).toInstant();
    }

    // ---- range

    @ParameterizedTest(name = "{0} to {1} -> valid: {2}")
    @DisplayName("A range runs from a day to a later or equal day, at most 92 days long")
    @CsvSource({
        "2026-12-14, 2026-12-14, true",
        "2026-09-14, 2026-12-14, true",
        "2026-09-13, 2026-12-14, false",
        "2026-12-15, 2026-12-14, false"
    })
    void testRange(LocalDate from, LocalDate to, boolean valid) {
        if (valid) {
            assertThat(KpiRange.of(from, to, 92).days()).last().isEqualTo(to);
        } else {
            assertThatThrownBy(() -> KpiRange.of(from, to, 92)).isInstanceOf(InvalidRequestException.class);
        }
    }

    // ---- utilization

    @Test
    @DisplayName("Short-use utilization is ride time over fleet time of the type: 6 hours of 2 bikes in a day is 12.5 %")
    void testShortUtilization() {
        List<RideSpan> rides = List.of(
            new RideSpan("E_BIKE", "SHORT", "Library", at(DAY, 8, 0), at(DAY, 12, 0)),
            new RideSpan("E_BIKE", "SHORT", "Library", at(DAY, 14, 0), at(DAY, 16, 0)),
            new RideSpan("CARGO_BIKE", "SHORT", "Library", at(DAY, 8, 0), at(DAY, 9, 0)));

        List<Utilization> utilization = BusinessKpis.utilization(ONE_DAY, CAMPUS,
            new Fleet(Map.of("E_BIKE", 2L, "CARGO_BIKE", 1L), Map.of()), rides, List.of(), LATER);

        assertThat(utilization).extracting(Utilization::bikeType, Utilization::shortUseInUsePercent)
            .contains(tuple("E_BIKE", new BigDecimal("12.50")), tuple("CARGO_BIKE", new BigDecimal("4.17")));
    }

    @Test
    @DisplayName("A ride across midnight counts in each day only for its own part; a ride in progress runs to now")
    void testRideAcrossMidnight() {
        KpiRange twoDays = KpiRange.of(DAY, DAY.plusDays(1), 92);
        List<RideSpan> rides = List.of(new RideSpan("E_BIKE", "SHORT", "Library", at(DAY, 18, 0), null));

        List<Utilization> utilization = BusinessKpis.utilization(twoDays, CAMPUS,
            new Fleet(Map.of("E_BIKE", 1L), Map.of()), rides, List.of(), at(DAY.plusDays(1), 6, 0));

        // 6 hours of 24 on the first day; on the second, the 6 hours so far of the 6 hours the day has had
        assertThat(utilization).extracting(Utilization::date, Utilization::shortUseInUsePercent)
            .containsExactly(tuple(DAY, new BigDecimal("25.00")), tuple(DAY.plusDays(1), new BigDecimal("100.00")));
    }

    @Test
    @DisplayName("Plan bikes are apart: the share of the plan bikes of the type held by a plan that day")
    void testPlanUtilization() {
        List<PlanSpan> plans = List.of(new PlanSpan("E_BIKE", DAY.minusDays(3), DAY),
            new PlanSpan("E_BIKE", DAY.plusDays(1), DAY.plusDays(30)));

        List<Utilization> utilization = BusinessKpis.utilization(ONE_DAY, CAMPUS,
            new Fleet(Map.of(), Map.of("E_BIKE", 4L)), List.of(), plans, LATER);

        assertThat(utilization).extracting(Utilization::bikeType, Utilization::shortUseInUsePercent,
            Utilization::planBikesHeldPercent).containsExactly(tuple("E_BIKE", null, new BigDecimal("25.00")));
    }

    @Test
    @DisplayName("Rides and plans of bikes retired since never push a share over 100 %")
    void testSharesAreCapped() {
        List<RideSpan> rides = List.of(
            new RideSpan("E_BIKE", "SHORT", "Library", at(DAY, 0, 0), at(DAY, 20, 0)),
            new RideSpan("E_BIKE", "SHORT", "Library", at(DAY, 0, 0), at(DAY, 20, 0)));
        List<PlanSpan> plans = List.of(new PlanSpan("E_BIKE", DAY, DAY), new PlanSpan("E_BIKE", DAY, DAY));

        List<Utilization> utilization = BusinessKpis.utilization(ONE_DAY, CAMPUS,
            new Fleet(Map.of("E_BIKE", 1L), Map.of("E_BIKE", 1L)), rides, plans, LATER);

        assertThat(utilization).singleElement().satisfies(day -> {
            assertThat(day.shortUseInUseHours()).isEqualByComparingTo("40.00");
            assertThat(day.shortUseInUsePercent()).isEqualByComparingTo("100.00");
            assertThat(day.planBikesHeld()).isEqualTo(2);
            assertThat(day.planBikesHeldPercent()).isEqualByComparingTo("100.00");
        });
    }

    // ---- availability

    @Test
    @DisplayName("A ticket spanning the edges of the range counts only its part of each day")
    void testTicketAcrossTheEdges() {
        List<TicketSpan> tickets = List.of(
            new TicketSpan("b-1", at(DAY.minusDays(2), 9, 0), null, null),
            new TicketSpan("b-2", at(DAY.minusDays(1), 18, 0), at(DAY, 12, 0), null));

        Availability availability = BusinessKpis.availability(ONE_DAY, CAMPUS, 10, tickets, LATER, 90);

        // 24 hours of the first bike and 12 of the second, of 240
        assertThat(availability.days()).singleElement().satisfies(day ->
            assertThat(day.maintenanceHours()).isEqualByComparingTo("36.00"));
        assertThat(availability.overallPercent()).isEqualByComparingTo("85.00");
    }

    @Test
    @DisplayName("Today counts up to now: one of two bikes out all morning is 50 % at noon, not 75 %")
    void testTodayCountsUpToNow() {
        List<TicketSpan> tickets = List.of(new TicketSpan("b-1", at(DAY, 0, 0), null, null));

        Availability availability = BusinessKpis.availability(ONE_DAY, CAMPUS, 2, tickets, at(DAY, 12, 0), 90);

        assertThat(availability.overallPercent()).isEqualByComparingTo("50.00");
    }

    @ParameterizedTest(name = "{0} hours in maintenance of 10 bikes -> {1} %, target met: {2}")
    @DisplayName("Availability is fleet time not in maintenance, against the 90 % target (BR-34)")
    @CsvSource({"0, 100.00, true", "24, 90.00, true", "25, 89.58, false"})
    void testAvailability(int hours, BigDecimal percent, boolean met) {
        // Tickets of one bike, one after the other, so that their hours add up.
        List<TicketSpan> tickets = hours == 0 ? List.of() : List.of(
            new TicketSpan("b-1", at(DAY, 0, 0), at(DAY.plusDays(1), 0, 0), null),
            new TicketSpan("b-2", at(DAY, 0, 0), at(DAY, hours - 24, 0), null));

        Availability availability = BusinessKpis.availability(ONE_DAY, CAMPUS, 10, tickets, LATER, 90);

        assertThat(availability.overallPercent()).isEqualByComparingTo(percent);
        assertThat(availability.met()).isEqualTo(met);
        assertThat(availability.targetPercent()).isEqualTo(90);
    }

    @Test
    @DisplayName("Overlapping tickets of one bike count its maintenance time once")
    void testOverlappingTickets() {
        List<TicketSpan> tickets = List.of(
            new TicketSpan("b-1", at(DAY, 0, 0), at(DAY, 12, 0), null),
            new TicketSpan("b-1", at(DAY, 6, 0), at(DAY, 18, 0), null));

        Availability availability = BusinessKpis.availability(ONE_DAY, CAMPUS, 1, tickets, LATER, 90);

        assertThat(availability.overallPercent()).isEqualByComparingTo("25.00");
    }

    // ---- uses, repairs, fines

    @Test
    @DisplayName("Uses per day per terminal count the rides started at the terminal that day")
    void testUses() {
        List<RideSpan> rides = List.of(
            new RideSpan("E_BIKE", "SHORT", "Library", at(DAY, 8, 0), at(DAY, 9, 0)),
            new RideSpan("E_BIKE", "PLAN", "Library", at(DAY, 23, 59), null),
            new RideSpan("E_BIKE", "SHORT", "Canteen", at(DAY, 10, 0), at(DAY, 11, 0)),
            new RideSpan("E_BIKE", "SHORT", "Library", at(DAY.minusDays(1), 23, 0), at(DAY, 1, 0)));

        assertThat(BusinessKpis.uses(ONE_DAY, CAMPUS, rides)).extracting(Uses::date, Uses::terminal, Uses::rides)
            .containsExactly(tuple(DAY, "Canteen", 1L), tuple(DAY, "Library", 2L));
    }

    @Test
    @DisplayName("Time to repair has its mean and 90th percentile; a ticket closed at its deadline is within the SLA")
    void testRepairs() {
        Instant opened = at(DAY, 8, 0);
        List<TicketSpan> closed = List.of(
            new TicketSpan("b-1", opened, opened.plusSeconds(3600), opened.plusSeconds(8 * 3600)),
            new TicketSpan("b-2", opened, opened.plusSeconds(2 * 3600), opened.plusSeconds(2 * 3600)),
            new TicketSpan("b-3", opened, opened.plusSeconds(9 * 3600), opened.plusSeconds(8 * 3600)));

        Repairs repairs = BusinessKpis.repairs(closed);

        assertThat(repairs.closed()).isEqualTo(3);
        assertThat(repairs.meanMinutes()).isEqualTo(240);
        assertThat(repairs.p90Minutes()).isEqualTo(540);
        assertThat(repairs.withinSlaPercent()).isEqualByComparingTo("66.67");
    }

    @Test
    @DisplayName("Without closed tickets there is no time to repair")
    void testNoRepairs() {
        Repairs repairs = BusinessKpis.repairs(List.of());

        assertThat(repairs.closed()).isZero();
        assertThat(repairs.meanMinutes()).isNull();
        assertThat(repairs.withinSlaPercent()).isNull();
    }

    @Test
    @DisplayName("Fines issued in the range, with their amount, and how many of them are paid")
    void testFines() {
        Fines fines = BusinessKpis.fines(List.of(new FineRow("PAID", new BigDecimal("0.50")),
            new FineRow("UNPAID", new BigDecimal("2.00")), new FineRow("PAID", new BigDecimal("10.00"))));

        assertThat(fines.issued()).isEqualTo(3);
        assertThat(fines.issuedAmount()).isEqualByComparingTo("12.50");
        assertThat(fines.paid()).isEqualTo(2);
    }
}
