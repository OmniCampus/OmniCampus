package pt.ua.tqs.omnicampus.plans.api;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.plans.application.LateReturnService;

@Tag(name = OpenApiConfig.PLANS)
@RestController
@RequestMapping("/api/operator/late-returns")
public class LateReturnController {

    private final LateReturnService lateReturns;

    public LateReturnController(LateReturnService lateReturns) {
        this.lateReturns = lateReturns;
    }

    /** The plan bikes still out after their last day, with their fine and the deposit left (BR-20). */
    @GetMapping
    @Operation(summary = "List the plan bikes still out, with their late-return fine and deposit refund (operator)")
    public List<LateReturnResponse> listLateReturns() {
        return lateReturns.listLateReturns();
    }
}
