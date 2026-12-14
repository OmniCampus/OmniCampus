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
 * @param lateReturnPerDay the fine of each day a plan bike is late (BR-20, default 2.00 EUR)
 * @param lateReturnForfeitDays the days after the end of a plan at which its deposit is forfeited and the plan is
 *     flagged NOT_RETURNED (BR-20, default 30)
 * @param contestWindow how long after a fine its user can contest it (BR-24, default 7 days)
 */
@ConfigurationProperties("app.fines")
public record FineRules(@DefaultValue("0.50") BigDecimal overtimePerBlock, @DefaultValue("15m") Duration overtimeBlock,
                        @DefaultValue("10.00") BigDecimal overtimeCap,
                        @DefaultValue("2.00") BigDecimal lateReturnPerDay,
                        @DefaultValue("30") int lateReturnForfeitDays,
                        @DefaultValue("7d") Duration contestWindow) {

    public BigDecimal overtimeAmount(long overtimeMinutes) {
        return OvertimeFine.amount(overtimeMinutes, overtimePerBlock, overtimeBlock, overtimeCap);
    }
}
