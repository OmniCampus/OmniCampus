package pt.ua.tqs.omnicampus.payments.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/**
 * The contest of a fine (Product Specification, FineContest; BR-24): the user's reason, then the client manager's
 * decision with a reply. It is part of its fine, which is contested at most once.
 */
@Embeddable
public class FineContest {

    @Enumerated(EnumType.STRING)
    @Column(name = "contest_status")
    private ContestStatus status;

    @Column(name = "contest_reason")
    private String reason;

    @Column(name = "contested_at")
    private Instant contestedAt;

    @Column(name = "contest_reply")
    private String reply;

    @Column(name = "contest_decided_at")
    private Instant decidedAt;

    @Column(name = "contest_decided_by")
    private String decidedBy;

    protected FineContest() {
    }

    FineContest(String reason, Instant contestedAt) {
        this.status = ContestStatus.PENDING;
        this.reason = reason;
        this.contestedAt = contestedAt;
    }

    void decide(ContestStatus decision, String replyToUser, String managerId, Instant now) {
        this.status = decision;
        this.reply = replyToUser;
        this.decidedBy = managerId;
        this.decidedAt = now;
    }

    public ContestStatus getStatus() {
        return status;
    }

    public String getReason() {
        return reason;
    }

    public Instant getContestedAt() {
        return contestedAt;
    }

    public String getReply() {
        return reply;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public String getDecidedBy() {
        return decidedBy;
    }
}
