package pt.ua.tqs.omnicampus.repository;

import java.time.Instant;

import pt.ua.tqs.omnicampus.domain.BikeState;

/**
 * What telemetry needs to know about a bike before applying a reading: where it is docked, its battery and its
 * lifecycle state, so the platform's own dock holds are not overwritten by the simulator.
 */
public record BikeTelemetryState(String id, String terminalId, Integer batteryPct, Instant batteryRoseAt,
                                 BikeState state) {
}
