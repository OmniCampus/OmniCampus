package pt.ua.tqs.omnicampus.policy.api;

import java.util.List;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;

/** The rules of use, which only the client manager reads and changes (BR-33). */
@Tag(name = OpenApiConfig.RULES)
@RestController
@RequestMapping("/api/rules")
public class RuleController {

    private final PolicyService policy;

    public RuleController(PolicyService policy) {
        this.policy = policy;
    }

    @GetMapping
    @Operation(summary = "Read the rules of use (client manager)")
    public List<RuleResponse> list() {
        return policy.rules();
    }

    @PatchMapping("/{key}")
    @Operation(summary = "Change a rule of use, recording the old value, the new one, the author and the time (client manager)")
    public RuleResponse change(Authentication authentication, @PathVariable String key,
                               @Valid @RequestBody RuleChangeRequest request) {
        return policy.change(authentication.getName(), key, request.value());
    }

    @GetMapping("/history")
    @Operation(summary = "Read the change history of the rules of use (client manager)")
    public List<RuleChangeResponse> history() {
        return policy.history();
    }
}
