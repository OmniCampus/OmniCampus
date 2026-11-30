package pt.ua.tqs.omnicampus.dto;

import java.util.EnumMap;
import java.util.Map;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.Terminal;

/**
 * A terminal with its free docks and the bikes available for short use: {@code availableBikes} counts the type
 * asked for (all types when none is), and {@code availableByType} always lists every type.
 */
public record TerminalResponse(
    String id, String name, int docks, int freeDocks, long availableBikes, Map<BikeType, Long> availableByType,
    double latitude, double longitude, boolean active
) {
    public static TerminalResponse of(Terminal t, long bikesDocked, Map<BikeType, Long> availableByType,
            BikeType type) {
        Map<BikeType, Long> byType = new EnumMap<>(BikeType.class);
        for (BikeType each : BikeType.values()) {
            byType.put(each, availableByType.getOrDefault(each, 0L));
        }
        long available = type == null
            ? byType.values().stream().mapToLong(Long::longValue).sum()
            : byType.get(type);
        return new TerminalResponse(t.getId(), t.getName(), t.getDocks(), (int) (t.getDocks() - bikesDocked),
            available, byType, t.getLatitude(), t.getLongitude(), t.isActive());
    }

    /** A terminal without any bike docked. */
    public static TerminalResponse empty(Terminal t) {
        return of(t, 0, Map.of(), null);
    }
}
