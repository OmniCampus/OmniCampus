package pt.ua.tqs.omnicampus.domain;

/**
 * A fault of a known bike, published by the fleet so the maintenance module opens a ticket for it (SCRUM-82, BR-29):
 * the two modules reach each other by events, never by calling into it.
 */
public record VehicleFaultReported(String bikeId, String code) {
}
