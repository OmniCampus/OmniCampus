package pt.ua.tqs.omnicampus.fleet.api;

import java.time.Instant;

/** A bike on its way to a terminal (SCRUM-74), until the operator confirms its arrival. */
public record BikeInTransitResponse(String bikeId, String frameNumber, String toTerminalId, Instant startedAt) {
}
