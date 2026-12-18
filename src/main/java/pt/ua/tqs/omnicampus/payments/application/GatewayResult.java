package pt.ua.tqs.omnicampus.payments.application;

/**
 * The answer of the payment gateway and, when it created one, the gateway reference of the payment or refund
 * (for Stripe, the PaymentIntent or Refund id). The reference lets a later refund or reconciliation find the
 * same gateway object instead of charging or refunding twice.
 */
public record GatewayResult(ChargeOutcome outcome, String reference) {

    public static GatewayResult of(ChargeOutcome outcome) {
        return new GatewayResult(outcome, null);
    }
}
