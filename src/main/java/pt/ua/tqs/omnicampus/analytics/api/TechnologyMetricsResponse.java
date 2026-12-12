package pt.ua.tqs.omnicampus.analytics.api;

import java.time.Instant;
import java.util.List;

import pt.ua.tqs.omnicampus.analytics.application.RequestMetrics.WindowSummary;

/**
 * The technology metrics of the client backoffice (SCRUM-85): the API in the last hour and the last day, the
 * telemetry, and the SLOs of the last hour. A figure without data is null, and so is whether its SLO is met.
 */
public record TechnologyMetricsResponse(Instant generatedAt, WindowSummary lastHour, WindowSummary lastDay,
                                        Telemetry telemetry, List<SloStatus> slos) {

    /** The lag of the readings applied in the last hour, and the bikes not heard from within the BR-04 max age. */
    public record Telemetry(long readingsLastHour, Long lagP50Ms, Long lagP95Ms, Long lagMaxMs, long staleBikes,
                            long staleAfterMinutes) {
    }

    /**
     * One SLO of the Product Specification: its target, the figure of the last hour, from how many requests or readings
     * it was computed, and whether it is met. A p95 of a few samples is the slowest of them, so read it with the count.
     */
    public record SloStatus(String id, String target, Number value, String unit, long samples, Boolean met) {
    }
}
