package pt.ua.tqs.omnicampus.maintenance.application;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;

/**
 * The severities of the faults the fleet reports ({@code app.maintenance.faults.*}), BR-29.
 *
 * @param high the fault codes whose ticket is HIGH (default brakes and lock); every other code gets a NORMAL ticket
 */
@ConfigurationProperties("app.maintenance.faults")
public record FaultRules(@DefaultValue({"BRAKE", "LOCK"}) List<String> high) {

    public TicketSeverity severityOf(String code) {
        return high.stream().anyMatch(highCode -> highCode.equalsIgnoreCase(code))
            ? TicketSeverity.HIGH
            : TicketSeverity.NORMAL;
    }
}
