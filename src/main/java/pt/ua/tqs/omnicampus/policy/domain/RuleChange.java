package pt.ua.tqs.omnicampus.policy.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One audited change of a rule of use: the old value, the new one, who changed it and when (BR-33). */
@Entity
@Table(name = "rule_changes")
public class RuleChange {

    @Id
    private String id;

    @Column(name = "rule_key", nullable = false)
    private String ruleKey;

    @Column(name = "old_value", nullable = false)
    private String oldValue;

    @Column(name = "new_value", nullable = false)
    private String newValue;

    @Column(name = "changed_by", nullable = false)
    private String changedBy;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    protected RuleChange() {
    }

    public RuleChange(String id, String ruleKey, String oldValue, String newValue, String changedBy, Instant changedAt) {
        this.id = id;
        this.ruleKey = ruleKey;
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.changedBy = changedBy;
        this.changedAt = changedAt;
    }

    public String getId() {
        return id;
    }

    public String getRuleKey() {
        return ruleKey;
    }

    public String getOldValue() {
        return oldValue;
    }

    public String getNewValue() {
        return newValue;
    }

    public String getChangedBy() {
        return changedBy;
    }

    public Instant getChangedAt() {
        return changedAt;
    }
}
