package pt.ua.tqs.omnicampus.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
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

    /** The caller's own rides (BR-02). */
    @GetMapping
    public List<RideResponse> list(Authentication authentication) {
        return rides.list(authentication.getName());
    }
}
