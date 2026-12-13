package pt.ua.tqs.omnicampus.analytics.application;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The rules of the business KPIs (SCRUM-83), {@code app.analytics.kpis.*}.
 *
 * @param availabilityTargetPercent the contractual availability of the fleet (default 90 %, BR-34)
 * @param maxRangeDays the longest date range a query may cover (default 92 days, a semester's quarter)
 * @param defaultRangeDays the days covered when no range is given, today included (default 7)
 */
@ConfigurationProperties("app.analytics.kpis")
public record KpiRules(@DefaultValue("90") int availabilityTargetPercent, @DefaultValue("92") int maxRangeDays,
                       @DefaultValue("7") int defaultRangeDays) {
}
