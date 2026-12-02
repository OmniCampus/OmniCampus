package pt.ua.tqs.omnicampus.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
import pt.ua.tqs.omnicampus.dto.BikeRequest;
import pt.ua.tqs.omnicampus.dto.BikeResponse;
import pt.ua.tqs.omnicampus.service.BikeService;

@Tag(name = OpenApiConfig.BIKES)
@RestController
@RequestMapping("/api/bikes")
public class BikeController {

    private final BikeService bikeService;

    public BikeController(BikeService bikeService) {
        this.bikeService = bikeService;
    }

    @PostMapping
    @Operation(summary = "Register a bike docked at a terminal (operator)")
    public ResponseEntity<BikeResponse> register(@Valid @RequestBody BikeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(bikeService.register(request));
    }

    /** Lifecycle commands of the operator (SCRUM-72, BR-26). */
    @PatchMapping("/{id}/activate")
    @Operation(summary = "Put a bike back into service (operator)")
    public BikeResponse activate(@PathVariable String id) {
        return bikeService.activate(id);
    }

    @PatchMapping("/{id}/deactivate")
    @Operation(summary = "Take an available bike out of service (operator)")
    public BikeResponse deactivate(@PathVariable String id) {
        return bikeService.deactivate(id);
    }

    @PatchMapping("/{id}/retire")
    @Operation(summary = "Retire a bike for good (operator)")
    public BikeResponse retire(@PathVariable String id) {
        return bikeService.retire(id);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a bike (operator)")
    public BikeResponse get(@PathVariable String id) {
        return bikeService.get(id);
    }
}
