package pt.ua.tqs.omnicampus.controller;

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

import jakarta.validation.Valid;
import pt.ua.tqs.omnicampus.dto.EndRideRequest;
import pt.ua.tqs.omnicampus.dto.RideRequest;
import pt.ua.tqs.omnicampus.dto.RideResponse;
import pt.ua.tqs.omnicampus.service.RideService;

@RestController
@RequestMapping("/api/rides")
public class RideController {

    private final RideService rides;

    public RideController(RideService rides) {
        this.rides = rides;
    }

    /** Starts a ride for the caller, an end user: their reservation of that bike, or an immediate use (SCRUM-46). */
    @PostMapping
    public ResponseEntity<RideResponse> start(Authentication authentication, @Valid @RequestBody RideRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(rides.start(authentication.getName(), request));
    }

    /** Ends the caller's ride by docking the bike at a terminal (SCRUM-47). */
    @PatchMapping("/{id}")
    public RideResponse end(Authentication authentication, @PathVariable String id,
                            @Valid @RequestBody EndRideRequest request) {
        return rides.end(authentication.getName(), id, request);
    }

    /** The caller's own rides (BR-02). */
    @GetMapping
    public List<RideResponse> list(Authentication authentication) {
        return rides.list(authentication.getName());
    }
}
