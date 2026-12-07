package pt.ua.tqs.omnicampus.payments.application;

/** The answer of the payment gateway to a charge (SCRUM-61). */
public enum ChargeOutcome {
    AUTHORISED,
    DECLINED
}
