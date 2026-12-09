package pt.ua.tqs.omnicampus.payments.domain;

/** What an attempt does at the gateway: take the plan price and deposit, or return the deposit (BR-14, BR-25). */
public enum PaymentKind {
    CHARGE,
    REFUND
}
