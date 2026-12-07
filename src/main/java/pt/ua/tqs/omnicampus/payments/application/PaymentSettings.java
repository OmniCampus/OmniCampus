package pt.ua.tqs.omnicampus.payments.application;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The policy of the payment port ({@code app.payments.*}, SCRUM-61): how long the gateway has to answer, and how many
 * times a call that did not take the charge is retried with the same idempotency key.
 *
 * @param timeout the deadline of one call to the gateway
 * @param attempts the most calls made for one charge, the first one included
 */
@ConfigurationProperties("app.payments")
public record PaymentSettings(@DefaultValue("10s") Duration timeout, @DefaultValue("2") int attempts) {
}
