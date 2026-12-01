package pt.ua.tqs.omnicampus.dto;

import java.time.Instant;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.PriorityClaim;
import pt.ua.tqs.omnicampus.domain.PriorityClaimStatus;
import pt.ua.tqs.omnicampus.domain.PriorityCriterion;

/**
 * A claim in the client manager's review queue (SCRUM-67, AC 3): the claim plus who declared it, so the manager can
 * accept or reject it. Only this role receives the claimant; the owner's own profile never carries it (BR-03).
 */
public record PriorityClaimReviewResponse(
    String id,
    String claimantName,
    String claimantEmail,
    PriorityCriterion criterion,
    PriorityClaimStatus status,
    Instant declaredAt,
    Instant decidedAt,
    String decisionReason
) {

    public static PriorityClaimReviewResponse of(PriorityClaim claim, AppUser claimant) {
        return new PriorityClaimReviewResponse(claim.getId(), claimant.getFullName(), claimant.getEmail(),
            claim.getCriterion(), claim.getStatus(), claim.getDeclaredAt(), claim.getDecidedAt(),
            claim.getDecisionReason());
    }
}
