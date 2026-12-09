package pt.ua.tqs.omnicampus.domain;

/**
 * A reservation expired as a no-show (SCRUM-59, BR-21), with the user's no-shows in the window the fine counts. A
 * listener in the payments module fines it in the same transaction.
 */
public record NoShowRecorded(String reservationId, String userId, long noShowsInWindow) {
}
