package pt.ua.tqs.omnicampus.fleet.api;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.fleet.application.RelocationService;

/** The bikes being relocated (SCRUM-74): no terminal shows them, so the operator finds here the arrivals to confirm. */
@Tag(name = OpenApiConfig.BIKES)
@RestController
@RequestMapping("/api/bikes/in-transit")
public class BikesInTransitController {

    private final RelocationService relocations;

    public BikesInTransitController(RelocationService relocations) {
        this.relocations = relocations;
    }

    @GetMapping
    @Operation(summary = "List the bikes in transit to a terminal, the longest on their way first (operator)")
    public List<BikeInTransitResponse> inTransit() {
        return relocations.inTransit();
    }
}
