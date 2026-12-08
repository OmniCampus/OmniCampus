package pt.ua.tqs.omnicampus.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.dto.ReservationRequest;
import pt.ua.tqs.omnicampus.dto.ReservationResponse;
import pt.ua.tqs.omnicampus.service.ReservationService;

@Tag(name = OpenApiConfig.RESERVATIONS)
@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    private final ReservationService reservations;

    public ReservationController(ReservationService reservations) {
        this.reservations = reservations;
    }

    /** Reserves a bike for the caller, an end user (SCRUM-45). */
    @PostMapping
    @Operation(summary = "Reserve a bike (end user)")
    public ResponseEntity<ReservationResponse> reserve(Authentication authentication,
                                                       @Valid @RequestBody ReservationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(reservations.reserve(authentication.getName(), request));
    }

    /** The caller cancels their reservation before its start time; the bike is free again (SCRUM-48, BR-09). */
    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel the caller's reservation before its start time (end user)")
    public ReservationResponse cancel(Authentication authentication, @PathVariable String id) {
        return reservations.cancel(authentication.getName(), id);
    }

    /** The caller's reservations; an admin can ask for any user's with {@code userId} (BR-02). */
    @GetMapping
    @Operation(summary = "List the caller's reservations; an admin can ask for any user's")
    public List<ReservationResponse> list(Authentication authentication, @RequestParam(required = false) String userId) {
        return reservations.list(authentication.getName(), userId);
    }
}
