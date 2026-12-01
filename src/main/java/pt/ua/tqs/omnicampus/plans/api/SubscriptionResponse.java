package pt.ua.tqs.omnicampus.plans.api;

/**
 * The outcome of asking for a plan: an ACTIVE plan with its bike, or, when no plan bike of the type is free, a
 * request WAITING in the waiting list (SCRUM-51).
 */
public record SubscriptionResponse(Outcome outcome, PlanResponse plan, WaitingRequestResponse waitingRequest) {

    public enum Outcome {
        ACTIVE,
        WAITING
    }

    public static SubscriptionResponse active(PlanResponse plan) {
        return new SubscriptionResponse(Outcome.ACTIVE, plan, null);
    }

    public static SubscriptionResponse waiting(WaitingRequestResponse request) {
        return new SubscriptionResponse(Outcome.WAITING, null, request);
    }
}
