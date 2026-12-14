package pt.ua.tqs.omnicampus.payments.domain;

/**
 * What an attempt does at the gateway: take the plan price and deposit, return the deposit (BR-14, BR-25) or a
 * contested fine (SCRUM-63, BR-24), or take the
 * price of the next period when the plan is renewed (SCRUM-53, BR-15).
 */
public enum PaymentKind {
    CHARGE,
    REFUND,
    RENEWAL
}
