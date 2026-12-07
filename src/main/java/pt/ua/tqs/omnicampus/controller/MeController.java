package pt.ua.tqs.omnicampus.controller;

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
import pt.ua.tqs.omnicampus.dto.ActivityResponse;
import pt.ua.tqs.omnicampus.dto.MyProfileResponse;
import pt.ua.tqs.omnicampus.dto.PriorityClaimRequest;
import pt.ua.tqs.omnicampus.dto.PriorityClaimResponse;
import pt.ua.tqs.omnicampus.service.ActivityService;
import pt.ua.tqs.omnicampus.service.PriorityClaimService;

/** The signed-in end user's profile and priority claims (SCRUM-67): only their own, never someone else's (BR-03). */
@Tag(name = OpenApiConfig.PRIORITY_CLAIMS)
@RestController
@RequestMapping("/api/me")
public class MeController {

    private final PriorityClaimService claims;
    private final ActivityService activity;

    public MeController(PriorityClaimService claims, ActivityService activity) {
        this.claims = claims;
        this.activity = activity;
    }

    @GetMapping
    @Operation(summary = "Own profile with the group, the priority tier and every claim")
    public MyProfileResponse profile(Authentication authentication) {
        return claims.profileOf(authentication.getName());
    }

    /** The caller's dashboard: current use, plan or waiting request, past rides and fines (SCRUM-68). */
    @GetMapping("/activity")
    @Operation(summary = "The caller's activity: current reservation or ride, plan, past rides and fines (end user)")
    public ActivityResponse activity(Authentication authentication) {
        return activity.of(authentication.getName());
    }

    @PostMapping("/priority-claims")
    @Operation(summary = "Declare a priority criterion; it counts only once the client manager verifies it")
    public ResponseEntity<PriorityClaimResponse> declare(Authentication authentication,
            @Valid @RequestBody PriorityClaimRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(claims.declare(authentication.getName(), request));
    }
}
