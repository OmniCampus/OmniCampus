package pt.ua.tqs.omnicampus.maintenance.application;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import pt.ua.tqs.omnicampus.maintenance.domain.ProblemCategory;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;

/**
 * The problems end users report ({@code app.maintenance.reports.*}), BR-29.
 *
 * @param safety the categories that are safety problems (default brakes and lock): their ticket is HIGH and takes the
 *               bike out of service; every other category gets a NORMAL ticket and the bike stays in service
 */
@ConfigurationProperties("app.maintenance.reports")
public record ReportRules(@DefaultValue({"BRAKES", "LOCK"}) List<String> safety) {

    public TicketSeverity severityOf(ProblemCategory category) {
        return safety.stream().anyMatch(name -> name.equalsIgnoreCase(category.name()))
            ? TicketSeverity.HIGH
            : TicketSeverity.NORMAL;
    }
}
