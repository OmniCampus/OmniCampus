package pt.ua.tqs.omnicampus.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import pt.ua.tqs.omnicampus.service.AvailabilityRules;
import pt.ua.tqs.omnicampus.service.ReservationRules;

/** Binds the availability rules ({@code app.availability.*}) and the reservation rules ({@code app.reservations.*}). */
@Configuration
@EnableConfigurationProperties({AvailabilityRules.class, ReservationRules.class})
public class ReservationConfig {
}
