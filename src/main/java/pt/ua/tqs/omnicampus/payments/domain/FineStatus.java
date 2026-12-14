package pt.ua.tqs.omnicampus.payments.domain;

/**
 * Where a fine stands. Only an UNPAID fine blocks new reservations, rides and plans (BR-23) and is charged; while its
 * contest is under review it is CONTESTED and does neither (BR-24). An accepted contest ends it as CANCELLED, or as
 * REFUNDED when it was already paid.
 */
public enum FineStatus {
    UNPAID,
    PAID,
    CONTESTED,
    CANCELLED,
    REFUNDED
}
