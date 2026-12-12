package pt.ua.tqs.omnicampus.fleet.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import pt.ua.tqs.omnicampus.domain.AvailabilityCriteria;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.DockCharging;

/**
 * The fleet dashboard of the operator (SCRUM-73), computed from the bikes and terminals as they are now. The flags use
 * the same rules as the rest of the platform: the reservation threshold and telemetry age of BR-04, and the
 * not-charging window of BR-10 ({@link DockCharging#isNotCharging}).
 */
public final class FleetDashboard {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final Comparator<StateCount> BY_USAGE_AND_STATE =
        Comparator.comparing(StateCount::usage).thenComparing(StateCount::state);

    private FleetDashboard() {
    }

    /** A terminal and how many docks it has. */
    public record TerminalRow(String id, String name, int docks) {
    }

    /** A bike as the dashboard needs it: its pool, state, the terminal where it is docked, battery and telemetry. */
    public record BikeRow(String id, String frameNumber, BikeUsage usage, BikeState state, String terminalId,
                          Integer batteryPct, Instant lastTelemetryAt, Instant batteryRoseAt) {
    }

    /** How many bikes of a pool are in a lifecycle state. */
    public record StateCount(BikeUsage usage, BikeState state, long bikes) {
    }

    /** A terminal: its docked bikes per pool and state, the share of its docks holding a bike, docks not charging. */
    public record TerminalStatus(String id, String name, int docks, long docked, BigDecimal occupancyPercent,
                                 long notChargingDocks, List<StateCount> bikes) {
    }

    /** A bike that needs the operator's attention, with where it is docked (null when it is not docked). */
    public record BikeFlag(String id, String frameNumber, BikeState state, String terminalId, Integer batteryPct,
                           Instant lastTelemetryAt) {

        static BikeFlag of(BikeRow bike) {
            return new BikeFlag(bike.id(), bike.frameNumber(), bike.state(), bike.terminalId(), bike.batteryPct(),
                bike.lastTelemetryAt());
        }
    }

    /** The bikes per pool and lifecycle state, short-reservation bikes first. */
    public static List<StateCount> states(Collection<BikeRow> bikes) {
        Map<BikeUsage, Map<BikeState, Long>> counts = bikes.stream().collect(Collectors.groupingBy(BikeRow::usage,
            () -> new EnumMap<>(BikeUsage.class),
            Collectors.groupingBy(BikeRow::state, () -> new EnumMap<>(BikeState.class), Collectors.counting())));
        return counts.entrySet().stream()
            .flatMap(usage -> usage.getValue().entrySet().stream()
                .map(state -> new StateCount(usage.getKey(), state.getKey(), state.getValue())))
            .sorted(BY_USAGE_AND_STATE)
            .toList();
    }

    /** Each terminal, in the order given, with its docked bikes, occupancy and docks not charging at {@code now}. */
    public static List<TerminalStatus> terminals(List<TerminalRow> terminals, Collection<BikeRow> bikes, Instant now,
                                                 Duration notChargingAfter) {
        Map<String, List<BikeRow>> docked = bikes.stream().filter(bike -> bike.terminalId() != null)
            .collect(Collectors.groupingBy(BikeRow::terminalId));
        return terminals.stream().map(terminal -> {
            List<BikeRow> here = docked.getOrDefault(terminal.id(), List.of());
            long notCharging = here.stream().filter(bike -> DockCharging.isNotCharging(true, bike.batteryPct(),
                bike.batteryRoseAt(), now, notChargingAfter)).count();
            return new TerminalStatus(terminal.id(), terminal.name(), terminal.docks(), here.size(),
                occupancy(here.size(), terminal.docks()), notCharging, states(here));
        }).toList();
    }

    /** Short-use bikes, not retired, whose battery is below the reservation threshold; the emptiest first. */
    public static List<BikeFlag> belowThreshold(Collection<BikeRow> bikes, AvailabilityCriteria criteria) {
        return bikes.stream()
            .filter(bike -> bike.usage() == BikeUsage.SHORT && bike.state() != BikeState.RETIRED)
            .filter(bike -> bike.batteryPct() != null && bike.batteryPct() < criteria.batteryThreshold())
            .sorted(Comparator.comparing(BikeRow::batteryPct).thenComparing(BikeRow::id))
            .map(BikeFlag::of)
            .toList();
    }

    /**
     * Bikes, not retired, with no telemetry newer than the limit of BR-04 (5 minutes by default); those that never
     * reported first, then the oldest.
     */
    public static List<BikeFlag> staleTelemetry(Collection<BikeRow> bikes, AvailabilityCriteria criteria) {
        return bikes.stream()
            .filter(bike -> bike.state() != BikeState.RETIRED)
            .filter(bike -> bike.lastTelemetryAt() == null || !bike.lastTelemetryAt().isAfter(criteria.telemetrySince()))
            .sorted(Comparator.comparing(BikeRow::lastTelemetryAt, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(BikeRow::id))
            .map(BikeFlag::of)
            .toList();
    }

    private static BigDecimal occupancy(long docked, int docks) {
        if (docks <= 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return BigDecimal.valueOf(docked).multiply(HUNDRED).divide(BigDecimal.valueOf(docks), 2, RoundingMode.HALF_UP);
    }
}
