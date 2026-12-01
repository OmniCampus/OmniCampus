package pt.ua.tqs.omnicampus.domain;

import java.util.Set;

/** The waiting-list tier of a user (BR-16): 1 is the highest priority, 4 the lowest. */
public enum PriorityTier {
    TIER_1(1),
    TIER_2(2),
    TIER_3(3),
    TIER_4(4);

    private final int rank;

    PriorityTier(int rank) {
        this.rank = rank;
    }

    public int rank() {
        return rank;
    }

    /**
     * The tier a user has: only verified claims count, and reduced mobility or a social support grant wins over a
     * verified distance, which in turn wins over the group (BR-16).
     */
    public static PriorityTier derive(UserGroup group, Set<PriorityCriterion> verifiedClaims) {
        if (verifiedClaims.contains(PriorityCriterion.REDUCED_MOBILITY)
            || verifiedClaims.contains(PriorityCriterion.SOCIAL_SUPPORT_GRANT)) {
            return TIER_1;
        }
        if (verifiedClaims.contains(PriorityCriterion.DISTANCE_OVER_3_KM)) {
            return TIER_2;
        }
        return group == UserGroup.STAFF ? TIER_4 : TIER_3;
    }
}
