package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.domain.PriorityClaim;
import pt.ua.tqs.omnicampus.domain.PriorityClaimStatus;
import pt.ua.tqs.omnicampus.domain.PriorityCriterion;

/** The state of a priority claim (BR-03): declared pending, decided once, and declared again after a rejection. */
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
    @DisplayName("Declaring a rejected claim again returns it to pending with a fresh date and no old verdict")
    void testRedeclare() {
        PriorityClaim claim = declare();
        claim.decide(PriorityClaimStatus.REJECTED, "no supporting document", "manager-1", DECIDED);

        claim.redeclare(AGAIN);

        assertThat(claim.getStatus()).isEqualTo(PriorityClaimStatus.PENDING);
        assertThat(claim.getDeclaredAt()).isEqualTo(AGAIN);
        assertThat(claim.getDecidedAt()).isNull();
        assertThat(claim.getDecisionReason()).isNull();
        assertThat(claim.getDecidedBy()).isNull();
    }

    private static PriorityClaim declare() {
        return PriorityClaim.declare("claim-1", "user-1", PriorityCriterion.REDUCED_MOBILITY, DECLARED);
    }
}
