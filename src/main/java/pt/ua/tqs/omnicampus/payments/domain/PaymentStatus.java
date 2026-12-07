package pt.ua.tqs.omnicampus.payments.domain;

/**
 * The result of one attempt to charge a fine (SCRUM-61, BR-25). An open attempt (PENDING, NO_ANSWER) may have been
 * charged: its idempotency key is asked for its status, never sent as a new charge.
 */
public enum PaymentStatus {
    PENDING,
    AUTHORISED,
    DECLINED,
    NO_ANSWER,
    FAILED
}
