package pt.ua.tqs.omnicampus.domain;

/**
 * Status of a short reservation. CONFIRMED is the active one, holding the bike (BR-07, BR-08); the statuses of
 * starting a ride (SCRUM-46), cancelling and no-shows (SCRUM-48) are added with those stories.
 */
public enum ReservationStatus {
    CONFIRMED
}
