package pt.ua.tqs.omnicampus.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import pt.ua.tqs.omnicampus.service.ReservationRules;

/** Binds the reservation rules from {@code app.reservations.*}. */
@Configuration
@EnableConfigurationProperties(ReservationRules.class)
public class ReservationConfig {
}
