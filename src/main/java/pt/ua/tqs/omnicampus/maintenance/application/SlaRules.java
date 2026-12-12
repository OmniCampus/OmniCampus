package pt.ua.tqs.omnicampus.maintenance.application;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;

/**
 * The SLA agreed with the client ({@code app.maintenance.sla.*}), BR-29.
 *
 * @param high the time to repair a HIGH ticket (default 8 hours)
 * @param normal the time to repair a NORMAL ticket (default 48 hours)
 * @param atRiskPercent a ticket with less than this share of its SLA time left is AT_RISK (default 25 %, BR-30)
 */
@ConfigurationProperties("app.maintenance.sla")
public record SlaRules(@DefaultValue("8h") Duration high, @DefaultValue("48h") Duration normal,
                       @DefaultValue("25") int atRiskPercent) {

    public Duration of(TicketSeverity severity) {
        return severity == TicketSeverity.HIGH ? high : normal;
    }
}
