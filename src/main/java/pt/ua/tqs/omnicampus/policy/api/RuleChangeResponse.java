package pt.ua.tqs.omnicampus.policy.api;

import java.time.Instant;

import pt.ua.tqs.omnicampus.policy.domain.RuleChange;

/** An audited change of a rule of use (BR-33). */
public record RuleChangeResponse(String rule, String oldValue, String newValue, String changedBy, Instant changedAt) {

    public static RuleChangeResponse of(RuleChange change) {
        return new RuleChangeResponse(change.getRuleKey(), change.getOldValue(), change.getNewValue(),
            change.getChangedBy(), change.getChangedAt());
    }
}
