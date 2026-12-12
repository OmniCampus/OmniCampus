package pt.ua.tqs.omnicampus.analytics.application;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Binds the SLO targets of the technology metrics and the rules of the business KPIs ({@code app.analytics.*}). */
@Configuration
@EnableConfigurationProperties({SloTargets.class, KpiRules.class})
public class AnalyticsConfig {
}
