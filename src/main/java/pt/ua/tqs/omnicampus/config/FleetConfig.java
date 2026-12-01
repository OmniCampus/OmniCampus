package pt.ua.tqs.omnicampus.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import pt.ua.tqs.omnicampus.service.ChargingRules;

/** Binds the charging rule of docked bikes ({@code app.charging.*}). */
@Configuration
@EnableConfigurationProperties(ChargingRules.class)
public class FleetConfig {
}
