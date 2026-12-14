package pt.ua.tqs.omnicampus.policy.application;

import java.math.BigDecimal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The default values of the rules the policy module owns (BR-33); the client manager overrides them at runtime.
 *
 * @param deposit the refundable deposit of a plan (BR-14, default 50.00 EUR)
 * @param terminalAllowedCapacity the most bikes a terminal may hold (BR-05, default 12)
 * @param noShowAmount the fine for a repeated no-show (BR-21, default 2.00 EUR)
 * @param noShowFineFrom the no-show in the window from which each one is fined (BR-21, default the third)
 * @param noShowWarnFrom the no-show in the window from which the user is warned (BR-21, default the second)
 * @param noShowWindowDays how far back the no-shows are counted (BR-21, default 30 days)
 * @param renewalWindowDays the last days of a plan, its last day included, in which it can be renewed (BR-15, default 7)
 * @param contestWindowDays for how many days after a fine its user can contest it (BR-24, default 7)
 */
@ConfigurationProperties("app.policy")
public record PolicyDefaults(@DefaultValue("50.00") BigDecimal deposit,
                             @DefaultValue("12") int terminalAllowedCapacity,
                             @DefaultValue("2.00") BigDecimal noShowAmount,
                             @DefaultValue("3") int noShowFineFrom,
                             @DefaultValue("2") int noShowWarnFrom,
                             @DefaultValue("30") int noShowWindowDays,
                             @DefaultValue("7") int renewalWindowDays,
                             @DefaultValue("7") int contestWindowDays) {
}
