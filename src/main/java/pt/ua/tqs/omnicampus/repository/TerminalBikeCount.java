package pt.ua.tqs.omnicampus.repository;

import pt.ua.tqs.omnicampus.domain.BikeType;

/** Docks of one terminal taken by bikes of one type, docked or on their way, and how many are available for short use. */
public record TerminalBikeCount(String terminalId, BikeType type, Long docked, Long available) {
}
