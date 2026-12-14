package pt.ua.tqs.omnicampus.payments.domain;

/** A contest waits for the client manager, who accepts or rejects it once (BR-24). */
public enum ContestStatus {
    PENDING,
    ACCEPTED,
    REJECTED
}
