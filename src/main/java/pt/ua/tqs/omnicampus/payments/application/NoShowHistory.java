package pt.ua.tqs.omnicampus.payments.application;

/**
 * BR-21: how many no-shows a user has inside the window the fine counts. The reservations module owns the count, so
 * the payments module never reads its repository.
 */
public interface NoShowHistory {

    long countInWindow(String userId);
}
