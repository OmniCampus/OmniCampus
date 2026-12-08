package pt.ua.tqs.omnicampus.dto;

import java.util.List;

import pt.ua.tqs.omnicampus.domain.Terminal;

/**
 * A terminal with its free docks and the short-use bikes in its docks, the ones that can be reserved first
 * (SCRUM-43). Free docks count every bike in a dock, also those in maintenance or held for a plan.
 */
public record TerminalDetailsResponse(String id, String name, int docks, int freeDocks, double latitude,
                                      double longitude, boolean active, List<DockedBikeResponse> bikes) {

    public static TerminalDetailsResponse of(Terminal terminal, long bikesDocked, List<DockedBikeResponse> bikes) {
        return new TerminalDetailsResponse(terminal.getId(), terminal.getName(), terminal.getDocks(),
            (int) (terminal.getDocks() - bikesDocked), terminal.getLatitude(), terminal.getLongitude(),
            terminal.isActive(), bikes);
    }
}
