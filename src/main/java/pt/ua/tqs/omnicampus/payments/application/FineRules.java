package pt.ua.tqs.omnicampus.payments.application;

import java.math.BigDecimal;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import pt.ua.tqs.omnicampus.payments.domain.NoShowFine;
import pt.ua.tqs.omnicampus.payments.domain.OvertimeFine;

/**
 * The configurable fine amounts ({@code app.fines.*}); the client sets them with SCRUM-84.
 *
 * @param overtimePerBlock the overtime fine per started block (BR-19, default 0.50 EUR)
 * @param overtimeBlock the length of a block of overtime (default 15 minutes)
 * @param overtimeCap the most a ride is fined for overtime (default 10.00 EUR)
 * @param noShowAmount the fine for a repeated no-show (BR-21, default 2.00 EUR)
 * @param noShowFineFrom the no-show in the window from which each one is fined (BR-21, default the third)
 * @param noShowWarnFrom the no-show in the window from which the user is warned (BR-21, default the second)
 * @param noShowWindow how far back the no-shows are counted (BR-21, default 30 days)
 */
@ConfigurationProperties("app.fines")
public record FineRules(@DefaultValue("0.50") BigDecimal overtimePerBlock, @DefaultValue("15m") Duration overtimeBlock,
                        @DefaultValue("10.00") BigDecimal overtimeCap, @DefaultValue("2.00") BigDecimal noShowAmount,
                        @DefaultValue("3") int noShowFineFrom, @DefaultValue("2") int noShowWarnFrom,
                        @DefaultValue("30d") Duration noShowWindow) {

    public BigDecimal overtimeAmount(long overtimeMinutes) {
        return OvertimeFine.amount(overtimeMinutes, overtimePerBlock, overtimeBlock, overtimeCap);
    }

    /** BR-21: the fine for the user whose last no-show was the {@code noShowsInWindow}-th in the window. */
    public BigDecimal noShowFine(long noShowsInWindow) {
        return NoShowFine.amount(noShowsInWindow, noShowFineFrom, noShowAmount);
    }

    /** BR-21: whether that many no-shows in the window already warn the user. */
    public boolean noShowWarning(long noShowsInWindow) {
        return noShowsInWindow >= noShowWarnFrom;
    }
}
