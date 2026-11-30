package pt.ua.tqs.omnicampus.maintenance.application;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Binds the SLA of maintenance tickets ({@code app.maintenance.sla.*}). */
@Configuration
@EnableConfigurationProperties(SlaRules.class)
public class MaintenanceConfig {
}
