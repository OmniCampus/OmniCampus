package pt.ua.tqs.omnicampus.repository;

/** The bikes docked at one terminal, whatever their state: each one takes a dock. */
public record TerminalOccupancy(String terminalId, Long docked) {
}
