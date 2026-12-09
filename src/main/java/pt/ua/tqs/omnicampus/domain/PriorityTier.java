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

    /** The tier of this rank, 1 to 4, as a waiting-list request stores it (SCRUM-55). */
    public static PriorityTier ofRank(int rank) {
        for (PriorityTier tier : values()) {
            if (tier.rank == rank) {
                return tier;
            }
        }
        throw new IllegalArgumentException("no priority tier of rank " + rank);
    }

    /**
     * The tier a user has (BR-16): 1 reduced mobility or a social support grant, 2 a student living more than 3 km
     * from campus, 3 any other student, 4 staff. Only verified claims count, and the tier 1 claims win over the
     * distance and over the group; the distance raises a student only, a staff member stays in tier 4.
     */
    public static PriorityTier derive(UserGroup group, Set<PriorityCriterion> verifiedClaims) {
        if (verifiedClaims.contains(PriorityCriterion.REDUCED_MOBILITY)
            || verifiedClaims.contains(PriorityCriterion.SOCIAL_SUPPORT_GRANT)) {
            return TIER_1;
        }
        if (group == UserGroup.STUDENT && verifiedClaims.contains(PriorityCriterion.DISTANCE_OVER_3_KM)) {
            return TIER_2;
        }
        return group == UserGroup.STAFF ? TIER_4 : TIER_3;
    }
}
