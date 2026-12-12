package pt.ua.tqs.omnicampus.maintenance.application;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Binds the SLA and the severities of faults and problem reports of maintenance tickets ({@code app.maintenance.*}). */
@Configuration
@EnableConfigurationProperties({SlaRules.class, FaultRules.class, ReportRules.class})
public class MaintenanceConfig {
}
