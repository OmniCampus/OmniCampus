package pt.ua.tqs.omnicampus.plans.domain;

/** The refundable deposit of a plan (BR-14): HELD from the payment until it is returned, then REFUNDED. */
public enum DepositStatus {
    HELD,
    REFUNDED
}
