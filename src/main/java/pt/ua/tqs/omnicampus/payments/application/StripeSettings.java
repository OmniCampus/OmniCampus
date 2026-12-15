package pt.ua.tqs.omnicampus.payments.application;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The Stripe test-mode configuration ({@code app.payments.stripe.*}). The keys come from the environment or GitHub
 * secrets, never from the repository; {@code apiBase} is overridden to point at WireMock in the adapter tests.
 */
@ConfigurationProperties("app.payments.stripe")
public record StripeSettings(@DefaultValue("") String secretKey, @DefaultValue("") String publishableKey,
                             @DefaultValue("https://api.stripe.com") String apiBase) {
}
