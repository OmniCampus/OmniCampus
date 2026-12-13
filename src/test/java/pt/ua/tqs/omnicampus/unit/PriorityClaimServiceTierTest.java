package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.PriorityClaim;
import pt.ua.tqs.omnicampus.domain.PriorityClaimStatus;
import pt.ua.tqs.omnicampus.domain.PriorityCriterion;
import pt.ua.tqs.omnicampus.domain.PriorityTier;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.UserGroup;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.repository.PriorityClaimRepository;
import pt.ua.tqs.omnicampus.service.PriorityClaimService;

/** The tier a waiting-list request is stored with (SCRUM-55): the user's group and verified claims (BR-03, BR-16). */
class PriorityClaimServiceTierTest {

    private static final Instant NOW = Instant.parse("2026-12-02T09:00:00Z");

    private final AppUserRepository users = mock(AppUserRepository.class);
    private final PriorityClaimRepository claims = mock(PriorityClaimRepository.class);
    private final PriorityClaimService service = new PriorityClaimService(users, claims, Clock.fixed(NOW, ZoneOffset.UTC));

    private void user(String id, UserGroup group) {
        AppUser user = new AppUser(id, id + "@uvs.example", "hash", "User " + id, Role.END_USER, group);
        when(users.findById(id)).thenReturn(Optional.of(user));
    }

    private PriorityClaim claim(String userId, PriorityCriterion criterion, PriorityClaimStatus status) {
        PriorityClaim claim = PriorityClaim.declare("c-" + criterion, userId, criterion, NOW);
        ReflectionTestUtils.setField(claim, "status", status);
        return claim;
    }

    @Test
    @DisplayName("A student with a verified reduced-mobility claim is in tier 1")
    void testVerifiedClaimCounts() {
        user("u-1", UserGroup.STUDENT);
        when(claims.findByUserIdOrderByDeclaredAt("u-1")).thenReturn(List.of(
            claim("u-1", PriorityCriterion.REDUCED_MOBILITY, PriorityClaimStatus.VERIFIED)));

        assertThat(service.tierOf("u-1")).isEqualTo(PriorityTier.TIER_1);
    }

    @Test
    @DisplayName("Pending and rejected claims do not count: the student stays in tier 3 (BR-03)")
    void testOnlyVerifiedClaimsCount() {
        user("u-2", UserGroup.STUDENT);
        when(claims.findByUserIdOrderByDeclaredAt("u-2")).thenReturn(List.of(
            claim("u-2", PriorityCriterion.SOCIAL_SUPPORT_GRANT, PriorityClaimStatus.PENDING),
            claim("u-2", PriorityCriterion.DISTANCE_OVER_3_KM, PriorityClaimStatus.REJECTED)));

        assertThat(service.tierOf("u-2")).isEqualTo(PriorityTier.TIER_3);
    }

    @Test
    @DisplayName("A staff member with no claims is in tier 4")
    void testStaff() {
        user("u-3", UserGroup.STAFF);

        assertThat(service.tierOf("u-3")).isEqualTo(PriorityTier.TIER_4);
    }

    @Test
    @DisplayName("An unknown user has no tier")
    void testUnknownUser() {
        assertThatThrownBy(() -> service.tierOf("nope")).isInstanceOf(ResourceNotFoundException.class);
    }
}
