package pt.ua.tqs.omnicampus.plans.domain;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;

/** BR-14: the payment deadline of an unpaid plan passed; the plan expired and its bike is free again. */
public class PlanPaymentExpiredException extends BusinessRuleViolationException {

    private static final long serialVersionUID = 1L;

    public PlanPaymentExpiredException() {
        super(RentalPlan.NOT_PENDING_PAYMENT);
    }
}
