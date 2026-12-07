package pt.ua.tqs.omnicampus.payments.application;

import java.math.BigDecimal;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import pt.ua.tqs.omnicampus.payments.domain.OvertimeFine;

/**
 * The configurable fine amounts ({@code app.fines.*}); the policy module reads them as defaults and the client manager
 * changes them at runtime with SCRUM-84.
 *
 * @param overtimePerBlock the overtime fine per started block (BR-19, default 0.50 EUR)
 * @param overtimeBlock the length of a block of overtime (default 15 minutes)
 * @param overtimeCap the most a ride is fined for overtime (default 10.00 EUR)
 */
@ConfigurationProperties("app.fines")
public record FineRules(@DefaultValue("0.50") BigDecimal overtimePerBlock, @DefaultValue("15m") Duration overtimeBlock,
                        @DefaultValue("10.00") BigDecimal overtimeCap) {

    public BigDecimal overtimeAmount(long overtimeMinutes) {
        return OvertimeFine.amount(overtimeMinutes, overtimePerBlock, overtimeBlock, overtimeCap);
    }
}
