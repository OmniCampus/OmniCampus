package pt.ua.tqs.omnicampus.plans.domain;

/**
 * PENDING_PAYMENT while the plan holds its bike but its price and deposit are unpaid (BR-14), EXPIRED when the payment
 * deadline passes first; ACTIVE once they are paid; CLOSED when the plan ended, its bike was returned and its deposit
 * went back; NOT_RETURNED when a plan bike is not back 30 days after the end (BR-20, SCRUM-58).
 */
public enum PlanStatus {
    PENDING_PAYMENT,
    EXPIRED,
    ACTIVE,
    CLOSED,
    NOT_RETURNED
}
