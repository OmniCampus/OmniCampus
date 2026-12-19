package pt.ua.tqs.omnicampus.payments.application;

/** The gateway references of a user's card: Stripe's customer id (optional) and payment method/token id. */
public record RegisteredCard(String customerId, String paymentMethodId) {
}
