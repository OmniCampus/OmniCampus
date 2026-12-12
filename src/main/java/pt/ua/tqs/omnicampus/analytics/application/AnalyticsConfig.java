package pt.ua.tqs.omnicampus.analytics.application;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Binds the SLO targets of the technology metrics ({@code app.analytics.slo.*}). */
@Configuration
@EnableConfigurationProperties(SloTargets.class)
public class AnalyticsConfig {
}
