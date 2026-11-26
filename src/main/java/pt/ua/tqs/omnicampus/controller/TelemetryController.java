package pt.ua.tqs.omnicampus.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.ua.tqs.omnicampus.dto.TelemetryStatsResponse;
import pt.ua.tqs.omnicampus.service.TelemetryService;

/** Telemetry ingestion counters, in the operator area (operators, technicians and admins). */
@RestController
@RequestMapping("/api/operator/telemetry")
public class TelemetryController {

    private final TelemetryService telemetryService;

    public TelemetryController(TelemetryService telemetryService) {
        this.telemetryService = telemetryService;
    }

    @GetMapping
    public TelemetryStatsResponse stats() {
        return telemetryService.stats();
    }
}
