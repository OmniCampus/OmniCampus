package pt.ua.tqs.omnicampus.plans.api;

/**
 * The outcome of asking for a plan: a plan PENDING_PAYMENT with its bike held, or, when no plan bike of the type is
 * free, a request WAITING in the waiting list. The plan becomes ACTIVE when it is paid (SCRUM-52, BR-14).
 */
public record SubscriptionResponse(Outcome outcome, PlanResponse plan, WaitingRequestResponse waitingRequest) {

    public enum Outcome {
        PENDING_PAYMENT,
        WAITING
    }

    public static SubscriptionResponse pendingPayment(PlanResponse plan) {
        return new SubscriptionResponse(Outcome.PENDING_PAYMENT, plan, null);
    }

    public static SubscriptionResponse waiting(WaitingRequestResponse request) {
        return new SubscriptionResponse(Outcome.WAITING, null, request);
    }
}
