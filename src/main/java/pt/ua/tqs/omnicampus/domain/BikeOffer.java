package pt.ua.tqs.omnicampus.domain;

/**
 * How a bike in a dock is shown in the details of its terminal (SCRUM-43): whether it can be taken now, and if not,
 * why. The values are listed in the order the details show them, the bikes that can be taken first.
 */
public enum BikeOffer {
    /** Can be reserved now (BR-04). */
    AVAILABLE,
    /** Below the battery threshold and charging in its dock (BR-04, BR-10). */
    CHARGING,
    /** Below the battery threshold and not charging, as BR-10 flags it. */
    NOT_CHARGING,
    /** No recent telemetry: its battery and position are not known (BR-04). */
    NO_RECENT_TELEMETRY,
    RESERVED,
    IN_MAINTENANCE,
    /** Held for rental plans, never offered for short use (BR-11). */
    PLAN_BIKE,
    UNAVAILABLE;

    public static BikeOffer of(Bike bike, AvailabilityCriteria criteria) {
        if (bike.getState() == BikeState.RESERVED) {
            return RESERVED;
        }
        if (bike.getState() == BikeState.MAINTENANCE) {
            return IN_MAINTENANCE;
        }
        if (bike.getState() != Bike.OFFERED_STATE) {
            return UNAVAILABLE;
        }
        if (bike.getUsage() != Bike.OFFERED_USAGE) {
            return PLAN_BIKE;
        }
        if (bike.isAvailableForShortUse(criteria)) {
            return AVAILABLE;
        }
        boolean fresh = bike.getLastTelemetryAt() != null && bike.getLastTelemetryAt().isAfter(criteria.telemetrySince());
        if (!fresh || bike.getBatteryPct() == null) {
            return NO_RECENT_TELEMETRY;
        }
        return bike.isCharging() ? CHARGING : NOT_CHARGING;
    }
}
