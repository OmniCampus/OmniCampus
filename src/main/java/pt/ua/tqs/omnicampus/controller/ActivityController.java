package pt.ua.tqs.omnicampus.controller;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.dto.ActivityResponse;
import pt.ua.tqs.omnicampus.service.ActivityService;

/** The end user's dashboard (SCRUM-68): only the caller's own data (BR-02). */
@Tag(name = OpenApiConfig.ACTIVITY)
@RestController
@RequestMapping("/api/me/activity")
public class ActivityController {

    private final ActivityService activity;

    public ActivityController(ActivityService activity) {
        this.activity = activity;
    }

    @GetMapping
    @Operation(summary = "The caller's activity: current reservation or ride, plan, past rides and money movements "
        + "(end user)")
    public ActivityResponse activity(Authentication authentication) {
        return activity.of(authentication.getName());
    }
}
