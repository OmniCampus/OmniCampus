package pt.ua.tqs.omnicampus.domain;

/**
 * How a docked short-use bike is shown in the details of its terminal (SCRUM-43): AVAILABLE can be reserved now;
 * CHARGING is below the battery threshold and cannot (BR-04); UNAVAILABLE has no recent telemetry, so its battery
 * and position are not known.
 */
public enum BikeOffer {
    AVAILABLE,
    CHARGING,
    UNAVAILABLE;

    public static BikeOffer of(Bike bike, AvailabilityCriteria criteria) {
        if (bike.isAvailableForShortUse(criteria)) {
            return AVAILABLE;
        }
        boolean fresh = bike.getLastTelemetryAt() != null && bike.getLastTelemetryAt().isAfter(criteria.telemetrySince());
        boolean known = bike.getState() == Bike.OFFERED_STATE && fresh && bike.getBatteryPct() != null;
        return known && bike.getBatteryPct() < criteria.batteryThreshold() ? CHARGING : UNAVAILABLE;
    }

    public boolean isReservable() {
        return this == AVAILABLE;
    }
}
