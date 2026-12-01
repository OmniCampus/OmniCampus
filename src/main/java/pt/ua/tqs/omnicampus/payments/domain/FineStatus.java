package pt.ua.tqs.omnicampus.payments.domain;

/** An UNPAID fine blocks new reservations, rides and plans (BR-23); paying it is SCRUM-61. */
public enum FineStatus {
    UNPAID,
    PAID
}
