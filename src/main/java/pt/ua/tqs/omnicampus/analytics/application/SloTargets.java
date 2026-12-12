package pt.ua.tqs.omnicampus.analytics.application;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The SLO targets of the Product Specification report (4.2) the technology metrics are checked against (SCRUM-85),
 * {@code app.analytics.slo.*}.
 *
 * @param reserveP95 SLO1: the p95 of POST /api/reservations stays below this (default 500 ms)
 * @param mapP95 SLO2: the p95 of GET /api/terminals stays below this (default 300 ms)
 * @param errorRatePercent SLO3: the share of 5xx responses stays below this percentage (default 1)
 * @param telemetryLagP95 SLO5: the p95 of the telemetry lag stays below this (default 5 seconds)
 */
@ConfigurationProperties("app.analytics.slo")
public record SloTargets(@DefaultValue("500ms") Duration reserveP95, @DefaultValue("300ms") Duration mapP95,
                         @DefaultValue("1") double errorRatePercent, @DefaultValue("5s") Duration telemetryLagP95) {
}
