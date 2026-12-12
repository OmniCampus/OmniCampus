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
 *               bike out of service; every other category gets a NORMAL ticket and the bike stays in service.
 *               They are bound as categories, so a misspelt name stops the start-up instead of downgrading a report
 * @param maxOpenSafety how many safety reports one user may have open at once (default 3): each takes a bike out of
 *                      service, so one account cannot empty the fleet
 */
@ConfigurationProperties("app.maintenance.reports")
public record ReportRules(@DefaultValue({"BRAKES", "LOCK"}) List<ProblemCategory> safety,
                          @DefaultValue("3") int maxOpenSafety) {

    public ReportRules {
        if (maxOpenSafety < 1) {
            throw new IllegalArgumentException("app.maintenance.reports.max-open-safety must be at least 1");
        }
    }

    public TicketSeverity severityOf(ProblemCategory category) {
        return safety.contains(category) ? TicketSeverity.HIGH : TicketSeverity.NORMAL;
    }
}
