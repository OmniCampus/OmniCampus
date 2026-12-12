package pt.ua.tqs.omnicampus.analytics.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import pt.ua.tqs.omnicampus.analytics.api.TechnologyMetricsResponse;
import pt.ua.tqs.omnicampus.analytics.api.TechnologyMetricsResponse.SloStatus;
import pt.ua.tqs.omnicampus.analytics.api.TechnologyMetricsResponse.Telemetry;
import pt.ua.tqs.omnicampus.analytics.application.RequestMetrics.WindowSummary;
import pt.ua.tqs.omnicampus.analytics.application.TelemetryLag.LagSummary;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.service.AvailabilityRules;

/**
 * Technology metrics computed from what the platform recorded (SCRUM-85, BR-34), checked against the SLOs of the
 * Product Specification. The bikes with stale telemetry are also a gauge, {@code omnicampus.telemetry.stale.bikes}.
 */
@Service
public class TechnologyMetricsService {

    static final String RESERVE = "POST /api/reservations";
    static final String MAP = "GET /api/terminals";
    private static final Duration HOUR = Duration.ofHours(1);
    private static final Duration DAY = Duration.ofDays(1);

    private final RequestMetrics requests;
    private final TelemetryLag lag;
    private final BikeRepository bikes;
    private final AvailabilityRules availability;
    private final SloTargets targets;
    private final Clock clock;

    public TechnologyMetricsService(RequestMetrics requests, TelemetryLag lag, BikeRepository bikes,
                                    AvailabilityRules availability, SloTargets targets, Clock clock,
                                    MeterRegistry registry) {
        this.requests = requests;
        this.lag = lag;
        this.bikes = bikes;
        this.availability = availability;
        this.targets = targets;
        this.clock = clock;
        Gauge.builder("omnicampus.telemetry.stale.bikes", this, TechnologyMetricsService::staleBikes)
            .description("Bikes in the fleet not heard from within the telemetry max age (BR-04)")
            .register(registry);
    }

    @Transactional(readOnly = true)
    public TechnologyMetricsResponse metrics() {
        WindowSummary hour = requests.summary(HOUR);
        LagSummary lagHour = lag.summary(HOUR);
        Telemetry telemetry = new Telemetry(lagHour.readings(), lagHour.p50Ms(), lagHour.p95Ms(), lagHour.maxMs(),
            staleBikes(), availability.telemetryMaxAge().toMinutes());
        List<SloStatus> slos = List.of(
            below("SLO1", "p95 of " + RESERVE + " < " + targets.reserveP95().toMillis() + " ms",
                requests.p95Ms(RESERVE, HOUR), targets.reserveP95()),
            below("SLO2", "p95 of " + MAP + " < " + targets.mapP95().toMillis() + " ms",
                requests.p95Ms(MAP, HOUR), targets.mapP95()),
            errorRate(hour.errorRatePercent()),
            below("SLO5", "p95 of the telemetry lag < " + targets.telemetryLagP95().toSeconds() + " s",
                lagHour.p95Ms(), targets.telemetryLagP95()));
        return new TechnologyMetricsResponse(clock.instant(), hour, requests.summary(DAY), telemetry, slos);
    }

    /** The bikes not retired whose last reading is older than the telemetry max age, or that never reported. */
    long staleBikes() {
        Instant since = clock.instant().minus(availability.telemetryMaxAge());
        return bikes.countStaleTelemetry(since);
    }

    private static SloStatus below(String id, String target, Long millis, Duration limit) {
        return new SloStatus(id, target, millis, "ms", millis == null ? null : millis < limit.toMillis());
    }

    private SloStatus errorRate(BigDecimal percent) {
        BigDecimal limit = BigDecimal.valueOf(targets.errorRatePercent());
        String target = "share of 5xx responses < " + limit.stripTrailingZeros().toPlainString() + " %";
        return new SloStatus("SLO3", target, percent, "%", percent == null ? null : percent.compareTo(limit) < 0);
    }
}
