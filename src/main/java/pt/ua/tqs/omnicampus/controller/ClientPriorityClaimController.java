package pt.ua.tqs.omnicampus.controller;

import java.util.List;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import pt.ua.tqs.omnicampus.domain.PriorityClaimStatus;
import pt.ua.tqs.omnicampus.dto.PriorityClaimResponse;
import pt.ua.tqs.omnicampus.dto.PriorityClaimReviewResponse;
import pt.ua.tqs.omnicampus.dto.PriorityDecisionRequest;
import pt.ua.tqs.omnicampus.service.PriorityClaimService;

/** The client manager reviews priority claims (SCRUM-67): pending by default, then accepts or rejects them. */
@RestController
@RequestMapping("/api/client/priority-claims")
public class ClientPriorityClaimController {

    private final PriorityClaimService claims;

    public ClientPriorityClaimController(PriorityClaimService claims) {
        this.claims = claims;
    }

    @GetMapping
    public List<PriorityClaimReviewResponse> list(
            @RequestParam(defaultValue = "PENDING") PriorityClaimStatus status) {
        return claims.list(status);
    }

    @PostMapping("/{id}/decision")
    public PriorityClaimResponse decide(Authentication authentication, @PathVariable String id,
            @Valid @RequestBody PriorityDecisionRequest request) {
        return claims.decide(authentication.getName(), id, request);
    }
}
