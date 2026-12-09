package pt.ua.tqs.omnicampus.policy.application;

import java.math.BigDecimal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The default values of the rules the policy module owns (BR-33); the client manager overrides them at runtime.
 *
 * @param deposit the refundable deposit of a plan (BR-14, default 50.00 EUR)
 * @param terminalAllowedCapacity the most bikes a terminal may hold (BR-05, default 12)
 */
@ConfigurationProperties("app.policy")
public record PolicyDefaults(@DefaultValue("50.00") BigDecimal deposit,
                             @DefaultValue("12") int terminalAllowedCapacity) {
}
