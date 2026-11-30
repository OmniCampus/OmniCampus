package pt.ua.tqs.omnicampus.domain;

/**
 * Status of a short reservation. CONFIRMED is the active one, holding the bike (BR-07, BR-08); STARTED means its ride
 * began (SCRUM-46). Cancelling and no-shows (SCRUM-48) are added with that story.
 */
public enum ReservationStatus {
    CONFIRMED,
    STARTED
}
