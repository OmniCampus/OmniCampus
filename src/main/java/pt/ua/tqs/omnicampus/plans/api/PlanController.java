package pt.ua.tqs.omnicampus.plans.api;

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
import pt.ua.tqs.omnicampus.plans.application.PlanService;

@RestController
@RequestMapping("/api/plans")
public class PlanController {

    private final PlanService plans;

    public PlanController(PlanService plans) {
        this.plans = plans;
    }

    /** Subscribes the caller, an end user, to a plan, or puts them in the waiting list (SCRUM-51). */
    @PostMapping
    public ResponseEntity<SubscriptionResponse> subscribe(Authentication authentication,
                                                          @Valid @RequestBody SubscribeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(plans.subscribe(authentication.getName(), request));
    }

    /** The caller's own plans (BR-02). */
    @GetMapping
    public List<PlanResponse> listOwn(Authentication authentication) {
        return plans.listOwn(authentication.getName());
    }
}
