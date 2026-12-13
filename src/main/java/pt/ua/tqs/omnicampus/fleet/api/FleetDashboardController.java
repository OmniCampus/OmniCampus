package pt.ua.tqs.omnicampus.fleet.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.fleet.application.FleetDashboardService;

/** The fleet dashboard (SCRUM-73), in the operator area (operators, technicians and admins). */
@Tag(name = OpenApiConfig.OPERATOR)
@RestController
@RequestMapping("/api/operator/fleet-dashboard")
public class FleetDashboardController {

    private final FleetDashboardService dashboard;

    public FleetDashboardController(FleetDashboardService dashboard) {
        this.dashboard = dashboard;
    }

    @GetMapping
    @Operation(summary = "Bikes per state and terminal, occupancy, docks not charging, low batteries, stale telemetry, "
        + "open tickets by SLA deadline and plans not returned")
    public FleetDashboardResponse dashboard() {
        return dashboard.dashboard();
    }
}
