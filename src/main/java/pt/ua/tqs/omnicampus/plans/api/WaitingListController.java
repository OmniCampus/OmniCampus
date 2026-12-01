package pt.ua.tqs.omnicampus.plans.api;

import java.util.List;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.ua.tqs.omnicampus.plans.application.PlanService;

/** The waiting list as each user sees it; requests join it through {@code POST /api/plans} (SCRUM-54). */
@RestController
@RequestMapping("/api/waiting-list-requests")
public class WaitingListController {

    private final PlanService plans;

    public WaitingListController(PlanService plans) {
        this.plans = plans;
    }

    /** The caller's own requests, with their position in the list (BR-02). */
    @GetMapping
    public List<WaitingRequestResponse> listOwn(Authentication authentication) {
        return plans.listOwnRequests(authentication.getName());
    }
}
