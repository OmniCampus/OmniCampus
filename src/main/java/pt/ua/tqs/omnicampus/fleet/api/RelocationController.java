package pt.ua.tqs.omnicampus.fleet.api;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.fleet.application.RelocationService;

/** Relocating bikes between terminals (SCRUM-74), under {@code /api/bikes}: operators and admins. */
@Tag(name = OpenApiConfig.BIKES)
@RestController
@RequestMapping("/api/bikes/{id}")
public class RelocationController {

    private final RelocationService relocations;

    public RelocationController(RelocationService relocations) {
        this.relocations = relocations;
    }

    @PostMapping("/relocations")
    @Operation(summary = "Start moving an available bike or one in maintenance to a terminal with a free dock (operator)")
    public ResponseEntity<RelocationResponse> relocate(Authentication authentication, @PathVariable String id,
                                                       @Valid @RequestBody RelocateBikeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(relocations.start(authentication.getName(), id, request));
    }

    @PatchMapping("/arrival")
    @Operation(summary = "Confirm a bike in transit arrived at its terminal (operator)")
    public RelocationResponse arrival(@PathVariable String id) {
        return relocations.arrive(id);
    }

    @GetMapping("/relocations")
    @Operation(summary = "The relocations of a bike, the latest first (operator)")
    public List<RelocationResponse> history(@PathVariable String id) {
        return relocations.history(id);
    }
}
