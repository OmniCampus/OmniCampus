package pt.ua.tqs.omnicampus.payments.api;

import java.util.List;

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
import pt.ua.tqs.omnicampus.payments.application.ContestReview;
import pt.ua.tqs.omnicampus.payments.application.FineContests;

/** Contesting a fine, and the client manager's decision (SCRUM-63, BR-24). */
@Tag(name = OpenApiConfig.FINES)
@RestController
@RequestMapping("/api/fines")
public class FineContestController {

    private final FineContests contests;
    private final ContestReview review;

    public FineContestController(FineContests contests, ContestReview review) {
        this.contests = contests;
        this.review = review;
    }

    /** The caller contests one of their fines; it does not block them while it is under review. */
    @PostMapping("/{id}/contest")
    @Operation(summary = "Contest one of the caller's fines within 7 days, with a reason (end user)")
    public FineResponse contest(Authentication authentication, @PathVariable String id,
            @Valid @RequestBody ContestRequest request) {
        return FineResponse.of(contests.contest(authentication.getName(), id, request.reason()));
    }

    /** The contests waiting for a decision. The fine says what it is for; who was fined is not needed to decide. */
    @GetMapping("/contests")
    @Operation(summary = "List the fines whose contest waits for a decision, the oldest first (client manager)")
    public List<FineResponse> pending() {
        return contests.pending().stream().map(FineResponse::of).toList();
    }

    @PostMapping("/{id}/contest/decision")
    @Operation(summary = "Accept a contest, which cancels or refunds the fine, or reject it, with a reply (client manager)")
    public FineResponse decide(Authentication authentication, @PathVariable String id,
            @Valid @RequestBody ContestDecisionRequest request) {
        return FineResponse.of(review.decide(authentication.getName(), id, request.accepted(), request.reply()));
    }
}
