package pt.ua.tqs.omnicampus.plans.domain;

/**
 * PENDING_PAYMENT while the plan holds its bike but its price and deposit are unpaid (BR-14), EXPIRED when the payment
 * deadline passes first; ACTIVE once they are paid; CLOSED when the plan ended, its bike was returned and its deposit
 * went back.
 */
public enum PlanStatus {
    PENDING_PAYMENT,
    EXPIRED,
    ACTIVE,
    CLOSED
}
