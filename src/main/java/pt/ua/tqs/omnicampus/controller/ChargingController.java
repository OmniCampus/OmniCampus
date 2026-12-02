package pt.ua.tqs.omnicampus.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.dto.NotChargingDockResponse;
import pt.ua.tqs.omnicampus.service.BikeService;

/** Docks flagged as not charging (SCRUM-49, BR-10), in the operator area (operators, technicians and admins). */
@Tag(name = OpenApiConfig.OPERATOR)
@RestController
@RequestMapping("/api/operator/not-charging-docks")
public class ChargingController {

    private final BikeService bikeService;

    public ChargingController(BikeService bikeService) {
        this.bikeService = bikeService;
    }

    @GetMapping
    @Operation(summary = "List the docks flagged as not charging, the longest flat battery first")
    public List<NotChargingDockResponse> notCharging() {
        return bikeService.notChargingDocks();
    }
}
