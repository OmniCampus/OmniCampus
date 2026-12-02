package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.domain.PriorityClaim;
import pt.ua.tqs.omnicampus.domain.PriorityClaimStatus;
import pt.ua.tqs.omnicampus.domain.PriorityCriterion;

/** The state of a priority claim (BR-03): declared pending, decided once, and never rewritten by a later one. */
class PriorityClaimTest {

    private static final Instant DECLARED = Instant.parse("2026-11-01T09:00:00Z");
    private static final Instant DECIDED = Instant.parse("2026-11-02T09:00:00Z");
    private static final Instant AGAIN = Instant.parse("2026-11-03T09:00:00Z");

    @Test
    @DisplayName("A new claim is pending and has no decision")
    void testDeclare() {
        PriorityClaim claim = declare();

        assertThat(claim.getStatus()).isEqualTo(PriorityClaimStatus.PENDING);
        assertThat(claim.getDeclaredAt()).isEqualTo(DECLARED);
        assertThat(claim.getDecidedAt()).isNull();
        assertThat(claim.getDecisionReason()).isNull();
        assertThat(claim.getDecidedBy()).isNull();
    }

    @Test
    @DisplayName("A rejection keeps its verdict, so a claim declared again is a different claim with its own row")
    void testRejectionIsKept() {
        PriorityClaim rejected = declare();
        rejected.decide(PriorityClaimStatus.REJECTED, "no supporting document", "manager-1", DECIDED);

        PriorityClaim again = PriorityClaim.declare("claim-2", "user-1", PriorityCriterion.REDUCED_MOBILITY, AGAIN);

        assertThat(again.getStatus()).isEqualTo(PriorityClaimStatus.PENDING);
        assertThat(again.getDeclaredAt()).isEqualTo(AGAIN);
        assertThat(rejected.getStatus()).isEqualTo(PriorityClaimStatus.REJECTED);
        assertThat(rejected.getDecisionReason()).isEqualTo("no supporting document");
        assertThat(rejected.getDecidedBy()).isEqualTo("manager-1");
        assertThat(rejected.getDecidedAt()).isEqualTo(DECIDED);
    }

    private static PriorityClaim declare() {
        return PriorityClaim.declare("claim-1", "user-1", PriorityCriterion.REDUCED_MOBILITY, DECLARED);
    }
}
