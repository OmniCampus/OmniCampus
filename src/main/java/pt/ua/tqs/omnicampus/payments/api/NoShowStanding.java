package pt.ua.tqs.omnicampus.payments.api;

/**
 * The caller's no-shows inside the window the fine counts (BR-21), and whether they have already been warned.
 */
public record NoShowStanding(int noShowsInWindow, boolean warned) {
}
