package pt.ua.tqs.omnicampus.dto;

/**
 * A terminal with its distance from where the user is (SCRUM-44): {@code availableBikes} counts the type asked for,
 * all types when none is.
 */
public record NearestTerminalResponse(String id, String name, double latitude, double longitude, long availableBikes,
                                      int freeDocks, long distanceMeters) {

    public static NearestTerminalResponse of(TerminalResponse terminal, long distanceMeters) {
        return new NearestTerminalResponse(terminal.id(), terminal.name(), terminal.latitude(), terminal.longitude(),
            terminal.availableBikes(), terminal.freeDocks(), distanceMeters);
    }
}
