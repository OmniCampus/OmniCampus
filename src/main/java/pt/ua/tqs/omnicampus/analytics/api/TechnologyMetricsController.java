package pt.ua.tqs.omnicampus.analytics.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import pt.ua.tqs.omnicampus.analytics.application.TechnologyMetricsService;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;

/** The technology metrics of the client backoffice (SCRUM-85). */
@Tag(name = OpenApiConfig.KPIS)
@RestController
@RequestMapping("/api/kpis")
public class TechnologyMetricsController {

    private final TechnologyMetricsService metrics;

    public TechnologyMetricsController(TechnologyMetricsService metrics) {
        this.metrics = metrics;
    }

    @GetMapping("/technology")
    @Operation(summary = "API latency and errors, telemetry lag and stale bikes, against the SLOs (client manager)")
    public TechnologyMetricsResponse technology() {
        return metrics.metrics();
    }
}
