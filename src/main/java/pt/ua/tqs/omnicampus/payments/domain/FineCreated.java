package pt.ua.tqs.omnicampus.payments.domain;

/** Published when a fine is created, so the payment service charges it at once (SCRUM-61, BR-25). */
public record FineCreated(String fineId) {
}
