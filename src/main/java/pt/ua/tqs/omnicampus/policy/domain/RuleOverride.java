package pt.ua.tqs.omnicampus.policy.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A rule of use the client manager changed from its default (BR-33); the default itself stays in configuration. */
@Entity
@Table(name = "rule_overrides")
public class RuleOverride {

    @Id
    @Column(name = "rule_key")
    private String ruleKey;

    @Column(nullable = false)
    private String value;

    protected RuleOverride() {
    }

    public RuleOverride(String ruleKey, String value) {
        this.ruleKey = ruleKey;
        this.value = value;
    }

    public String getRuleKey() {
        return ruleKey;
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }
}
