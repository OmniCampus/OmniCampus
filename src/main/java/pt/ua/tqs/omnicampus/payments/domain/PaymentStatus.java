package pt.ua.tqs.omnicampus.payments.domain;

/** The result of one attempt to charge a fine (SCRUM-61); NO_ANSWER is retried with the same idempotency key. */
public enum PaymentStatus {
    AUTHORISED,
    DECLINED,
    NO_ANSWER
}
