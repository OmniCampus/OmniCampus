package pt.ua.tqs.omnicampus.fleet.api;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.fleet.application.InspectionService;

/** The inspection of a returned bike (SCRUM-60), under {@code /api/bikes}: operators and admins. */
@Tag(name = OpenApiConfig.BIKES)
@RestController
@RequestMapping("/api/bikes/{id}/inspection")
public class InspectionController {

    private final InspectionService inspections;

    public InspectionController(InspectionService inspections) {
        this.inspections = inspections;
    }

    @PostMapping
    @Operation(summary = "Inspect a returned bike: fine its damage to the last user, from a plan's deposit first, and "
        + "refund what is left of the deposit (operator)")
    public InspectionResponse inspect(@PathVariable String id, @Valid @RequestBody InspectionRequest request) {
        return inspections.inspect(id, request);
    }
}
