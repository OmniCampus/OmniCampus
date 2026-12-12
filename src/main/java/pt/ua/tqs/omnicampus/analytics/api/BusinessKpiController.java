package pt.ua.tqs.omnicampus.analytics.api;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import pt.ua.tqs.omnicampus.analytics.application.BusinessKpiService;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;

/** The business KPIs of the client backoffice (SCRUM-83). */
@Tag(name = OpenApiConfig.KPIS)
@RestController
@RequestMapping("/api/kpis")
public class BusinessKpiController {

    private final BusinessKpiService kpis;

    public BusinessKpiController(BusinessKpiService kpis) {
        this.kpis = kpis;
    }

    @GetMapping("/business")
    @Operation(summary = "Utilization, availability, uses, plans, repairs and fines of a date range (client manager)")
    public BusinessKpisResponse business(
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return kpis.kpis(from, to);
    }
}
