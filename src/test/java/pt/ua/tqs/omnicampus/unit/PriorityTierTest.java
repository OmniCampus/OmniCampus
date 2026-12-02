package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.domain.PriorityCriterion;
import pt.ua.tqs.omnicampus.domain.PriorityTier;
import pt.ua.tqs.omnicampus.domain.UserGroup;

/** BR-16: the priority tier of a user comes from their group and their verified claims. */
class PriorityTierTest {

    @ParameterizedTest(name = "{0} with verified [{1}] -> tier {2}")
    @DisplayName("Reduced mobility or social support wins, then a student distance, then student, then staff")
    @CsvSource({
        "STUDENT, REDUCED_MOBILITY, 1",
        "STAFF, SOCIAL_SUPPORT_GRANT, 1",
        "STUDENT, REDUCED_MOBILITY;DISTANCE_OVER_3_KM, 1",
        "STAFF, DISTANCE_OVER_3_KM;REDUCED_MOBILITY, 1",
        "STUDENT, DISTANCE_OVER_3_KM, 2",
        "STAFF, DISTANCE_OVER_3_KM, 4",
        "STUDENT, '', 3",
        "STAFF, '', 4"
    })
    void testTier(UserGroup group, String verified, int tier) {
        assertThat(PriorityTier.derive(group, criteria(verified)).rank()).isEqualTo(tier);
    }

    @Test
    @DisplayName("No verified claim leaves a student in the lowest end-user tier")
    void testNoVerifiedClaim() {
        assertThat(PriorityTier.derive(UserGroup.STUDENT, Set.of()).rank()).isEqualTo(3);
    }

    private static Set<PriorityCriterion> criteria(String verified) {
        if (verified.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(verified.split(";"))
            .map(String::trim)
            .map(PriorityCriterion::valueOf)
            .collect(Collectors.toSet());
    }
}
