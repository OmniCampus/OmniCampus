package pt.ua.tqs.omnicampus.analytics.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * The business KPIs of the client backoffice (SCRUM-83), computed from recorded rides, plans, tickets and fines
 * (BR-34). Pure functions of the records, the range and the time zone, so each rule is tested on its own.
 *
 * <p>The platform does not record how many bikes the fleet had on a past day, so every day of the range is measured
 * against the fleet of today: the figures of old days are approximate after bikes were added or retired. Rides of bikes
 * retired since still count, so a share of the fleet is capped at 100 %. A day still running counts up to now only.
 */
public final class BusinessKpis {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal SECONDS_PER_HOUR = BigDecimal.valueOf(3600);

    private BusinessKpis() {
    }

    /** The bikes not retired, by type: short-use and plan bikes apart. */
    public record Fleet(Map<String, Long> shortUse, Map<String, Long> plan) {
    }

    /** A ride of a bike of this type and usage, from a terminal; {@code end} is null while it is in progress. */
    public record RideSpan(String bikeType, String usage, String fromTerminal, Instant start, Instant end) {
    }

    /** A plan that held a bike of this type from its first to its last day. */
    public record PlanSpan(String bikeType, LocalDate startDate, LocalDate endDate) {
    }

    /** A ticket of a bike from its opening to its closing (null while open), with its SLA deadline. */
    public record TicketSpan(String bikeId, Instant opened, Instant closed, Instant deadline) {
    }

    /** A fine with its status and amount. */
    public record FineRow(String status, BigDecimal amount) {
    }

    /**
     * One day of one bike type: hours in use of its short-use bikes over their fleet time, and how many of its plan
     * bikes a plan held. A share is null when the type has no bike of that usage.
     */
    public record Utilization(LocalDate date, String bikeType, long shortUseBikes, BigDecimal shortUseInUseHours,
                              BigDecimal shortUseInUsePercent, long planBikes, long planBikesHeld,
                              BigDecimal planBikesHeldPercent) {
    }

    /** One day of the fleet: hours of bikes in maintenance and the share of fleet time not in maintenance. */
    public record AvailabilityDay(LocalDate date, long fleetBikes, BigDecimal maintenanceHours, BigDecimal percent) {
    }

    /** Availability over the range against the contractual target (BR-34); met is null without a fleet. */
    public record Availability(int targetPercent, BigDecimal overallPercent, Boolean met, List<AvailabilityDay> days) {
    }

    /** Rides started at a terminal on a day. */
    public record Uses(LocalDate date, String terminal, long rides) {
    }

    /** Tickets closed in the range: time to repair and the share closed by their deadline. */
    public record Repairs(long closed, Long meanMinutes, Long p90Minutes, BigDecimal withinSlaPercent) {
    }

    /** Fines issued in the range, their amount and how many are paid. */
    public record Fines(long issued, BigDecimal issuedAmount, long paid) {
    }

    public static List<Utilization> utilization(KpiRange range, ZoneId zone, Fleet fleet, List<RideSpan> rides,
                                                List<PlanSpan> plans, Instant now) {
        TreeSet<String> types = new TreeSet<>(fleet.shortUse().keySet());
        types.addAll(fleet.plan().keySet());
        List<Utilization> result = new ArrayList<>();
        for (LocalDate day : range.days()) {
            Instant dayStart = day.atStartOfDay(zone).toInstant();
            Instant dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant();
            long daySeconds = overlap(dayStart, now, dayStart, dayEnd);
            for (String type : types) {
                long shortBikes = fleet.shortUse().getOrDefault(type, 0L);
                long inUse = rides.stream().filter(ride -> ride.bikeType().equals(type) && "SHORT".equals(ride.usage()))
                    .mapToLong(ride -> overlap(ride.start(), ride.end() == null ? now : ride.end(), dayStart, dayEnd))
                    .sum();
                long planBikes = fleet.plan().getOrDefault(type, 0L);
                long held = plans.stream().filter(plan -> plan.bikeType().equals(type)
                    && !day.isBefore(plan.startDate()) && !day.isAfter(plan.endDate())).count();
                result.add(new Utilization(day, type, shortBikes, hours(inUse),
                    cappedShare(inUse, shortBikes * daySeconds), planBikes, held, cappedShare(held, planBikes)));
            }
        }
        return result;
    }

    public static Availability availability(KpiRange range, ZoneId zone, long fleetBikes, List<TicketSpan> tickets,
                                            Instant now, int targetPercent) {
        Map<String, List<TicketSpan>> byBike = tickets.stream().collect(Collectors.groupingBy(TicketSpan::bikeId));
        List<AvailabilityDay> days = new ArrayList<>();
        long totalDown = 0;
        long totalFleet = 0;
        for (LocalDate day : range.days()) {
            Instant dayStart = day.atStartOfDay(zone).toInstant();
            Instant dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant();
            long down = byBike.values().stream().mapToLong(spans -> downtime(spans, dayStart, dayEnd, now)).sum();
            long fleetSeconds = fleetBikes * overlap(dayStart, now, dayStart, dayEnd);
            totalDown += down;
            totalFleet += fleetSeconds;
            days.add(new AvailabilityDay(day, fleetBikes, hours(down), available(down, fleetSeconds)));
        }
        BigDecimal overall = available(totalDown, totalFleet);
        Boolean met = overall == null ? null : overall.compareTo(BigDecimal.valueOf(targetPercent)) >= 0;
        return new Availability(targetPercent, overall, met, days);
    }

    public static List<Uses> uses(KpiRange range, ZoneId zone, List<RideSpan> rides) {
        Map<LocalDate, Map<String, Long>> counts = new TreeMap<>();
        for (RideSpan ride : rides) {
            LocalDate day = ride.start().atZone(zone).toLocalDate();
            if (!day.isBefore(range.from()) && !day.isAfter(range.to())) {
                counts.computeIfAbsent(day, d -> new TreeMap<>()).merge(ride.fromTerminal(), 1L, Long::sum);
            }
        }
        List<Uses> result = new ArrayList<>();
        counts.forEach((day, terminals) -> terminals.forEach((terminal, n) -> result.add(new Uses(day, terminal, n))));
        return result;
    }

    public static Repairs repairs(List<TicketSpan> closed) {
        if (closed.isEmpty()) {
            return new Repairs(0, null, null, null);
        }
        List<Long> minutes = closed.stream().map(ticket -> Duration.between(ticket.opened(), ticket.closed()).toMinutes())
            .sorted().toList();
        long mean = Math.round(minutes.stream().mapToLong(Long::longValue).average().orElse(0));
        long within = closed.stream().filter(ticket -> !ticket.closed().isAfter(ticket.deadline())).count();
        return new Repairs(closed.size(), mean, Percentiles.of(minutes, 90), share(within, closed.size()));
    }

    public static Fines fines(List<FineRow> fines) {
        BigDecimal amount = fines.stream().map(FineRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add)
            .setScale(2, RoundingMode.HALF_UP);
        long paid = fines.stream().filter(fine -> "PAID".equals(fine.status())).count();
        return new Fines(fines.size(), amount, paid);
    }

    /** The seconds the bike spent with at least one ticket open in the day; overlapping tickets count once. */
    private static long downtime(List<TicketSpan> spans, Instant dayStart, Instant dayEnd, Instant now) {
        List<TicketSpan> sorted = spans.stream().sorted(Comparator.comparing(TicketSpan::opened)).toList();
        long total = 0;
        Instant coveredUntil = dayStart;
        for (TicketSpan span : sorted) {
            Instant from = max(span.opened(), coveredUntil);
            Instant to = min(span.closed() == null ? now : span.closed(), dayEnd);
            if (to.isAfter(from)) {
                total += Duration.between(from, to).toSeconds();
                coveredUntil = to;
            }
        }
        return total;
    }

    private static long overlap(Instant start, Instant end, Instant dayStart, Instant dayEnd) {
        Instant from = max(start, dayStart);
        Instant to = min(end, dayEnd);
        return to.isAfter(from) ? Duration.between(from, to).toSeconds() : 0;
    }

    private static Instant max(Instant a, Instant b) {
        return a.isAfter(b) ? a : b;
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    private static BigDecimal hours(long seconds) {
        return BigDecimal.valueOf(seconds).divide(SECONDS_PER_HOUR, 2, RoundingMode.HALF_UP);
    }

    /** {@code part} over {@code whole} in percent with 2 decimals, or null when the whole is zero. */
    private static BigDecimal share(long part, long whole) {
        return whole == 0 ? null
            : BigDecimal.valueOf(part).multiply(HUNDRED).divide(BigDecimal.valueOf(whole), 2, RoundingMode.HALF_UP);
    }

    /** A share of the fleet of today, at most 100 %: bikes retired since are in the part but not in the whole. */
    private static BigDecimal cappedShare(long part, long whole) {
        return share(Math.min(part, whole), whole);
    }

    private static BigDecimal available(long down, long fleet) {
        BigDecimal downShare = share(down, fleet);
        return downShare == null ? null : HUNDRED.subtract(downShare).setScale(2, RoundingMode.HALF_UP);
    }
}
