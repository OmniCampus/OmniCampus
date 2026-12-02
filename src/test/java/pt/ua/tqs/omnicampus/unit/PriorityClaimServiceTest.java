package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.PriorityClaim;
import pt.ua.tqs.omnicampus.domain.PriorityClaimStatus;
import pt.ua.tqs.omnicampus.domain.PriorityCriterion;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.UserGroup;
import pt.ua.tqs.omnicampus.dto.PriorityClaimRequest;
import pt.ua.tqs.omnicampus.dto.PriorityClaimResponse;
import pt.ua.tqs.omnicampus.dto.PriorityDecisionRequest;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.repository.PriorityClaimRepository;
import pt.ua.tqs.omnicampus.service.PriorityClaimService;

/** Declaring a criterion when another claim of it exists (BR-03). */
class PriorityClaimServiceTest {

    private static final String EMAIL = "ines@uvs.example";
    private static final Instant NOW = Instant.parse("2026-11-30T16:00:00Z");

    private final AppUserRepository users = mock(AppUserRepository.class);
    private final PriorityClaimRepository claims = mock(PriorityClaimRepository.class);
    private final PriorityClaimService service = new PriorityClaimService(users, claims,
        Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void setUp() {
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(
            new AppUser("u-1", EMAIL, "hash", "Ines Tester", Role.END_USER, UserGroup.STUDENT)));
        when(claims.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    @DisplayName("A rejected criterion is declared again in a new pending claim, keeping the old one on record")
    void testRedeclareAfterRejection() {
        // Only a live (non-rejected) claim is a duplicate, so the repository finds none here.
        when(claims.findByUserIdAndCriterionAndStatusNot("u-1", PriorityCriterion.REDUCED_MOBILITY,
            PriorityClaimStatus.REJECTED)).thenReturn(Optional.empty());

        PriorityClaimResponse response = service.declare(EMAIL,
            new PriorityClaimRequest(PriorityCriterion.REDUCED_MOBILITY));

        ArgumentCaptor<PriorityClaim> saved = ArgumentCaptor.forClass(PriorityClaim.class);
        verify(claims).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getId()).isNotBlank();
        assertThat(saved.getValue().getStatus()).isEqualTo(PriorityClaimStatus.PENDING);
        assertThat(saved.getValue().getDeclaredAt()).isEqualTo(NOW);
        assertThat(response.status()).isEqualTo(PriorityClaimStatus.PENDING);
    }

    @Test
    @DisplayName("A pending or verified claim of the same criterion is a duplicate")
    void testLiveClaimIsADuplicate() {
        PriorityClaim pending = PriorityClaim.declare("claim-1", "u-1", PriorityCriterion.REDUCED_MOBILITY, NOW);
        when(claims.findByUserIdAndCriterionAndStatusNot("u-1", PriorityCriterion.REDUCED_MOBILITY,
            PriorityClaimStatus.REJECTED)).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> service.declare(EMAIL,
            new PriorityClaimRequest(PriorityCriterion.REDUCED_MOBILITY)))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage(PriorityClaimService.DUPLICATE_CLAIM);
        verify(claims, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Losing the race to declare the same criterion is the same 409 as declaring it twice")
    void testConcurrentDeclarationIsADuplicate() {
        when(claims.findByUserIdAndCriterionAndStatusNot("u-1", PriorityCriterion.REDUCED_MOBILITY,
            PriorityClaimStatus.REJECTED)).thenReturn(Optional.empty());
        when(claims.saveAndFlush(any())).thenThrow(
            new DataIntegrityViolationException("uq_priority_claims_live"));

        assertThatThrownBy(() -> service.declare(EMAIL,
            new PriorityClaimRequest(PriorityCriterion.REDUCED_MOBILITY)))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage(PriorityClaimService.DUPLICATE_CLAIM);
    }

    @Test
    @DisplayName("A claim another manager decided meanwhile is the same 409, not a silent overwrite")
    void testConcurrentDecisionIsAlreadyDecided() {
        PriorityClaim pending = PriorityClaim.declare("claim-1", "u-1", PriorityCriterion.REDUCED_MOBILITY, NOW);
        when(claims.findById("claim-1")).thenReturn(Optional.of(pending));
        when(users.findByEmail("manager@uvs.example")).thenReturn(Optional.of(
            new AppUser("m-1", "manager@uvs.example", "hash", "Manager", Role.CLIENT_MANAGER, UserGroup.STAFF)));
        // The other manager's transaction committed first, so this one fails the version check on flush.
        when(claims.saveAndFlush(any())).thenThrow(
            new ObjectOptimisticLockingFailureException(PriorityClaim.class, "claim-1"));

        assertThatThrownBy(() -> service.decide("manager@uvs.example", "claim-1",
            new PriorityDecisionRequest(PriorityClaimStatus.VERIFIED, null)))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage(PriorityClaimService.ALREADY_DECIDED);
    }
}
