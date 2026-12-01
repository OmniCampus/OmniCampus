package pt.ua.tqs.omnicampus.service;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The charging rule of docked bikes ({@code app.charging.*}).
 *
 * @param notChargingAfter a dock is flagged as not charging when its bike's battery has not risen for this long while
 *                         below 100 % (BR-10, default 60 minutes)
 */
@ConfigurationProperties("app.charging")
public record ChargingRules(@DefaultValue("60m") Duration notChargingAfter) {
}
