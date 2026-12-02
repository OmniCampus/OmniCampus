package pt.ua.tqs.omnicampus.dto;

import java.time.Instant;

import pt.ua.tqs.omnicampus.domain.PriorityClaim;
import pt.ua.tqs.omnicampus.domain.PriorityClaimStatus;
import pt.ua.tqs.omnicampus.domain.PriorityCriterion;

/**
 * A priority claim as its owner and the client manager see it (SCRUM-67). The owner's user id is included because the
 * client manager reviews other users' claims; no other role ever receives this record (BR-03).
 */
public record PriorityClaimResponse(
    String id,
    String userId,
    PriorityCriterion criterion,
    PriorityClaimStatus status,
    Instant declaredAt,
    Instant decidedAt,
    String decisionReason
) {

    public static PriorityClaimResponse of(PriorityClaim claim) {
        return new PriorityClaimResponse(claim.getId(), claim.getUserId(), claim.getCriterion(), claim.getStatus(),
            claim.getDeclaredAt(), claim.getDecidedAt(), claim.getDecisionReason());
    }
}
