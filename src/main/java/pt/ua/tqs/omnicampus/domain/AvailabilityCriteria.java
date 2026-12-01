package pt.ua.tqs.omnicampus.domain;

import java.time.Instant;

/**
 * The values of BR-04 at one moment: the oldest telemetry still fresh and the lowest battery a bike may have to be
 * offered for use. Built from the configured rules by {@code AvailabilityRules#at(Instant)}.
 *
 * @param telemetrySince a bike is offered only if its last telemetry is later than this
 * @param batteryThreshold a bike is offered only if its battery is at least this percentage
 */
public record AvailabilityCriteria(Instant telemetrySince, int batteryThreshold) {
}
