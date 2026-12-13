package pt.ua.tqs.omnicampus.plans.api;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.plans.application.PlanService;

@Tag(name = OpenApiConfig.PLANS)
@RestController
@RequestMapping("/api/plans")
public class PlanController {

    private final PlanService plans;

    public PlanController(PlanService plans) {
        this.plans = plans;
    }

    /** Subscribes the caller, an end user, to a plan, or puts them in the waiting list (SCRUM-51). */
    @PostMapping
    @Operation(summary = "Subscribe to a rental plan, or join the waiting list when no bike is free (end user)")
    public ResponseEntity<SubscriptionResponse> subscribe(Authentication authentication,
                                                          @Valid @RequestBody SubscribeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(plans.subscribe(authentication.getName(), request));
    }

    /** The caller's own plans (BR-02). */
    @GetMapping
    @Operation(summary = "List the caller's plans")
    public List<PlanResponse> listOwn(Authentication authentication) {
        return plans.listOwn(authentication.getName());
    }

    /** The caller confirms (pays) their plan: its price and deposit in one authorisation (SCRUM-52, BR-14). */
    @PostMapping("/{id}/payment")
    @Operation(summary = "Pay the caller's plan price and deposit in one charge (end user)")
    public PlanResponse pay(Authentication authentication, @PathVariable String id) {
        return plans.pay(authentication.getName(), id);
    }

    /**
     * The caller confirms the end of the plan with its bike docked, at its end or early, and gets the deposit back but
     * not the price; the bike waits for the operator's inspection (SCRUM-52, SCRUM-53, BR-14, BR-15).
     */
    @PostMapping("/{id}/close")
    @Operation(summary = "End the caller's plan with its bike docked and refund its deposit, not its price (end user)")
    public PlanResponse close(Authentication authentication, @PathVariable String id) {
        return plans.close(authentication.getName(), id);
    }

    /** The caller renews the plan in its last 7 days, paying the next period (SCRUM-53, BR-15). */
    @PostMapping("/{id}/renewal")
    @Operation(summary = "Renew the caller's plan in its last 7 days for another period of its type (end user)")
    public PlanResponse renew(Authentication authentication, @PathVariable String id) {
        return plans.renew(authentication.getName(), id);
    }
}
