package pt.ua.tqs.omnicampus.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.dto.TelemetryStatsResponse;
import pt.ua.tqs.omnicampus.service.TelemetryService;

/** Telemetry ingestion counters, in the operator area (operators, technicians and admins). */
@Tag(name = OpenApiConfig.OPERATOR)
@RestController
@RequestMapping("/api/operator/telemetry")
public class TelemetryController {

    private final TelemetryService telemetryService;

    public TelemetryController(TelemetryService telemetryService) {
        this.telemetryService = telemetryService;
    }

    @GetMapping
    @Operation(summary = "Get the telemetry ingestion counters")
    public TelemetryStatsResponse stats() {
        return telemetryService.stats();
    }
}
