package pt.ua.tqs.omnicampus.plans.domain;

/**
 * The refundable deposit of a plan (BR-14): HELD from the payment until it is returned, then REFUNDED; a deposit fully
 * taken by the fines of the plan (BR-20) is FORFEITED.
 */
public enum DepositStatus {
    HELD,
    REFUNDED,
    FORFEITED
}
