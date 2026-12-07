package pt.ua.tqs.omnicampus.policy.api;

import pt.ua.tqs.omnicampus.policy.domain.RuleKey;

/** One rule of use with its current value, in the canonical form the code reads. */
public record RuleResponse(String key, String value) {

    public static RuleResponse of(RuleKey key, String value) {
        return new RuleResponse(key.slug(), value);
    }
}
