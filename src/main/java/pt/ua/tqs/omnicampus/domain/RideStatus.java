package pt.ua.tqs.omnicampus.domain;

/** Status of a ride. IN_PROGRESS is the active one, holding the bike (BR-07, BR-08); ENDED once docked (SCRUM-47). */
public enum RideStatus {
    IN_PROGRESS,
    ENDED
}
