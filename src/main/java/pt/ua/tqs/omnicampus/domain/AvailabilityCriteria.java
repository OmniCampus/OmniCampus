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

    /** Whether telemetry of this time is still fresh; a bike that never reported (null) is not. */
    public boolean isFresh(Instant lastTelemetryAt) {
        return lastTelemetryAt != null && lastTelemetryAt.isAfter(telemetrySince);
    }

    /** Whether this battery is enough for use; one never reported (null) is not, as its charge is unknown. */
    public boolean hasBattery(Integer batteryPct) {
        return batteryPct != null && batteryPct >= batteryThreshold;
    }
}
