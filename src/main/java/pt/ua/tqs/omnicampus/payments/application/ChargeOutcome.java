package pt.ua.tqs.omnicampus.payments.application;

/**
 * The answer of the payment gateway to a charge (SCRUM-61, BR-25). PENDING is "not settled yet": the charge may or
 * may not have been made, so it is never repeated, only asked for its status. FAILED is a call that did not take the
 * charge, so the fine can be charged again under a new key.
 */
public enum ChargeOutcome {
    AUTHORISED,
    DECLINED,
    PENDING,
    FAILED
}
