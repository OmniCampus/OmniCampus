package pt.ua.tqs.omnicampus.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A priority criterion declared by a user (BR-03); it counts for the tier only after verification (BR-16). */
@Entity
@Table(name = "priority_claims")
public class PriorityClaim {

    @Id
    private String id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PriorityCriterion criterion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PriorityClaimStatus status;

    @Column(name = "declared_at", nullable = false)
    private Instant declaredAt;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decision_reason")
    private String decisionReason;

    @Column(name = "decided_by")
    private String decidedBy;

    protected PriorityClaim() {
    }

    private PriorityClaim(String id, String userId, PriorityCriterion criterion, Instant declaredAt) {
        this.id = id;
        this.userId = userId;
        this.criterion = criterion;
        this.status = PriorityClaimStatus.PENDING;
        this.declaredAt = declaredAt;
    }

    public static PriorityClaim declare(String id, String userId, PriorityCriterion criterion, Instant declaredAt) {
        return new PriorityClaim(id, userId, criterion, declaredAt);
    }

    /** Records the client manager's decision; the service checks the reason a rejection needs. */
    public void decide(PriorityClaimStatus decision, String reason, String managerId, Instant now) {
        this.status = decision;
        this.decisionReason = reason;
        this.decidedBy = managerId;
        this.decidedAt = now;
    }

    /** A rejected claim may be declared again (AC 1): back to pending, with the earlier verdict cleared. */
    public void redeclare(Instant now) {
        this.status = PriorityClaimStatus.PENDING;
        this.declaredAt = now;
        this.decidedAt = null;
        this.decisionReason = null;
        this.decidedBy = null;
    }

    public String getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public PriorityCriterion getCriterion() {
        return criterion;
    }

    public PriorityClaimStatus getStatus() {
        return status;
    }

    public Instant getDeclaredAt() {
        return declaredAt;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public String getDecisionReason() {
        return decisionReason;
    }

    public String getDecidedBy() {
        return decidedBy;
    }
}
