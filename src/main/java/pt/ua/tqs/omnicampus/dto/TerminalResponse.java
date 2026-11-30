package pt.ua.tqs.omnicampus.dto;

import pt.ua.tqs.omnicampus.domain.Terminal;

public record TerminalResponse(
    String id, String name, int docks, int freeDocks, double latitude, double longitude, boolean active
) {
    public static TerminalResponse of(Terminal t) {
        return new TerminalResponse(t.getId(), t.getName(), t.getDocks(), t.getDocks() - t.getBikeCount(),
            t.getLatitude(), t.getLongitude(), t.isActive());
    }
}
