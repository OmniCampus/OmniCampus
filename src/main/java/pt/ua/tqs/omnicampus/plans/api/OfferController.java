package pt.ua.tqs.omnicampus.plans.api;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.plans.application.PlanService;

/**
 * The offers the waiting list hands out (BR-18). An offer is the waiting-list request that received it, so its id is
 * the request id the user also sees in {@code GET /api/waiting-list-requests}, with the deadline to answer it.
 */
@Tag(name = OpenApiConfig.OFFERS)
@RestController
@RequestMapping("/api/offers")
public class OfferController {

    private final PlanService plans;

    public OfferController(PlanService plans) {
        this.plans = plans;
    }

    /** Accepts the caller's offer in time: the plan of the held bike is activated (BR-14). */
    @PostMapping("/{id}/accept")
    @Operation(summary = "Accept an offer in time, which activates the plan of its bike (end user)")
    public PlanResponse accept(Authentication authentication, @PathVariable String id) {
        return plans.acceptOffer(authentication.getName(), id);
    }

    /** Declines the caller's offer: the bike goes to the next applicant (BR-18). */
    @PostMapping("/{id}/decline")
    @Operation(summary = "Decline an offer, and the next applicant receives the bike (end user)")
    public ResponseEntity<Void> decline(Authentication authentication, @PathVariable String id) {
        plans.declineOffer(authentication.getName(), id);
        return ResponseEntity.noContent().build();
    }
}
