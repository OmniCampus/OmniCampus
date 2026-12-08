package pt.ua.tqs.omnicampus.domain;

/**
 * Status of a short reservation. CONFIRMED is the active one, holding the bike (BR-07, BR-08); STARTED means its ride
 * began (SCRUM-46); CANCELLED and NO_SHOW released the bike without a ride (SCRUM-48, BR-09).
 */
public enum ReservationStatus {
    CONFIRMED,
    STARTED,
    CANCELLED,
    NO_SHOW
}
