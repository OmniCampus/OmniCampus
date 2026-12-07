package pt.ua.tqs.omnicampus.plans.domain;

/**
 * PENDING_PAYMENT while the plan holds its bike but its price and deposit are unpaid; ACTIVE once they are paid
 * (BR-14); CLOSED when the plan ended, its bike was returned and its deposit went back.
 */
public enum PlanStatus {
    PENDING_PAYMENT,
    ACTIVE,
    CLOSED
}
