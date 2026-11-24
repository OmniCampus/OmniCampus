package pt.ua.tqs.omnicampus.repository;

/** Number of bikes docked at one terminal. */
public record TerminalBikeCount(String terminalId, long bikes) {
}
