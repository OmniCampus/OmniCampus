package pt.ua.tqs.omnicampus.service;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The configurable rules of short reservations ({@code app.reservations.*}).
 *
 * @param maxDuration the longest short reservation (BR-06, default 120 minutes); the client sets it with SCRUM-84
 */
@ConfigurationProperties("app.reservations")
public record ReservationRules(@DefaultValue("120m") Duration maxDuration) {
}
