package pt.ua.tqs.omnicampus.plans.application;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Binds the plan rules and the academic calendar ({@code app.plans.*}). */
@Configuration
@EnableConfigurationProperties(PlanRules.class)
public class PlansConfig {
}
