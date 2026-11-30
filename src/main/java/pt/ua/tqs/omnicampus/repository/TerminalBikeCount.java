package pt.ua.tqs.omnicampus.repository;

import pt.ua.tqs.omnicampus.domain.BikeType;

/** Bikes of one type docked at one terminal, and how many of them are available for short use. */
public record TerminalBikeCount(String terminalId, BikeType type, Long docked, Long available) {
}
