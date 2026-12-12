package pt.ua.tqs.omnicampus.maintenance.api;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.maintenance.application.ProblemReportService;

/** The caller's problem reports (SCRUM-75), under {@code /api/me}: an end user sees only their own. */
@Tag(name = OpenApiConfig.TICKETS)
@RestController
@RequestMapping("/api/me/problem-reports")
public class ProblemReportController {

    private final ProblemReportService reports;

    public ProblemReportController(ProblemReportService reports) {
        this.reports = reports;
    }

    @PostMapping
    @Operation(summary = "Report a problem with a bike; it opens a maintenance ticket (end user)")
    public ResponseEntity<ProblemReportResponse> report(Authentication authentication,
                                                        @Valid @RequestBody ProblemReportRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(reports.report(authentication.getName(), request));
    }

    @GetMapping
    @Operation(summary = "List the caller's problem reports with the status of their tickets (end user)")
    public List<ProblemReportResponse> mine(Authentication authentication) {
        return reports.mine(authentication.getName());
    }
}
