package pt.ua.tqs.omnicampus.service;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The configurable rules of short reservations ({@code app.reservations.*}).
 *
 * @param maxDuration the longest short reservation (BR-06, default 120 minutes); the policy module reads it as the
 *                    default and the client manager changes it with SCRUM-84
 * @param maxLeadTime how far ahead a short reservation may start (BR-06, default 24 hours), decided by the Product
 *                    Owner in SCRUM-90
 */
@ConfigurationProperties("app.reservations")
public record ReservationRules(@DefaultValue("120m") Duration maxDuration, @DefaultValue("24h") Duration maxLeadTime) {
}
