package pt.ua.tqs.omnicampus.dto;

import java.util.EnumMap;
import java.util.Map;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.domain.TerminalAvailability;

/**
 * A terminal with its free docks and the bikes available for short use: {@code availableBikes} counts the type
 * asked for (all types when none is), and {@code availableByType} always lists every type.
 * {@code availability} is the derived empty/full/available state of the terminal (US-02): it counts every type, so
 * asking for one type cannot report an empty terminal while another type is on offer.
 */
public record TerminalResponse(
    String id, String name, int docks, int freeDocks, long availableBikes, Map<BikeType, Long> availableByType,
    double latitude, double longitude, boolean active, TerminalAvailability availability
) {
    public static TerminalResponse of(Terminal t, long bikesDocked, Map<BikeType, Long> availableByType,
            BikeType type) {
        Map<BikeType, Long> byType = new EnumMap<>(BikeType.class);
        for (BikeType each : BikeType.values()) {
            byType.put(each, availableByType.getOrDefault(each, 0L));
        }
        long offered = byType.values().stream().mapToLong(Long::longValue).sum();
        long available = type == null ? offered : byType.get(type);
        int freeDocks = (int) (t.getDocks() - bikesDocked);
        return new TerminalResponse(t.getId(), t.getName(), t.getDocks(), freeDocks, available, byType,
            t.getLatitude(), t.getLongitude(), t.isActive(), TerminalAvailability.of(offered, freeDocks));
    }

    /** A terminal without any bike docked. */
    public static TerminalResponse empty(Terminal t) {
        return of(t, 0, Map.of(), null);
    }
}
