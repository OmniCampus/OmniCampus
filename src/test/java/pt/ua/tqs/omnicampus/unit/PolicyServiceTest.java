package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.UserGroup;
import pt.ua.tqs.omnicampus.payments.application.FineRules;
import pt.ua.tqs.omnicampus.plans.application.PlanRules;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.policy.api.RuleResponse;
import pt.ua.tqs.omnicampus.policy.application.PolicyDefaults;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;
import pt.ua.tqs.omnicampus.policy.domain.InvalidRuleValueException;
import pt.ua.tqs.omnicampus.policy.domain.RuleChange;
import pt.ua.tqs.omnicampus.policy.domain.RuleOverride;
import pt.ua.tqs.omnicampus.policy.infrastructure.RuleChangeRepository;
import pt.ua.tqs.omnicampus.policy.infrastructure.RuleOverrideRepository;
import pt.ua.tqs.omnicampus.service.ReservationRules;
import pt.ua.tqs.omnicampus.service.UserService;

/** BR-33: the policy module reads the defaults, applies the overrides and audits every change. */
class PolicyServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");

    private final RuleOverrideRepository overrides = mock(RuleOverrideRepository.class);
    private final RuleChangeRepository changes = mock(RuleChangeRepository.class);
    private final UserService users = mock(UserService.class);
    private final PolicyService service = new PolicyService(overrides, changes,
        new ReservationRules(Duration.ofMinutes(120), Duration.ofHours(24), Duration.ofMinutes(15)),
        new PlanRules(CAMPUS, 30, new BigDecimal("15.00"), new BigDecimal("60.00"), new BigDecimal("100.00"),
            Duration.ofHours(48), List.of(LocalDate.parse("2027-02-05")), List.of(LocalDate.parse("2027-07-31")),
            Duration.ofHours(48)),
        new FineRules(new BigDecimal("0.50"), Duration.ofMinutes(15), new BigDecimal("10.00"),
            new BigDecimal("2.00"), 30),
        new PolicyDefaults(new BigDecimal("50.00"), 12, new BigDecimal("2.00"), 3, 2, 30, 7, 7), users,
        Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    @DisplayName("A repeated no-show is fined from the third in the window, and the second already warns (BR-21)")
    void testNoShowRules() {
        assertThat(service.noShowFine(2)).isEqualByComparingTo("0.00");
        assertThat(service.noShowFine(3)).isEqualByComparingTo("2.00");
        assertThat(service.noShowWarning(1)).isFalse();
        assertThat(service.noShowWarning(2)).isTrue();
        assertThat(service.noShowWindow()).isEqualTo(Duration.ofDays(30));
    }

    @BeforeEach
    void noOverride() {
        when(overrides.findById(anyString())).thenReturn(Optional.empty());
        when(overrides.findByIdForUpdate(anyString())).thenReturn(Optional.empty());
        when(overrides.findAll()).thenReturn(List.of());
        when(changes.findAllByOrderByChangedAtDesc()).thenReturn(List.of());
    }

    @Test
    @DisplayName("Without a client change, every rule reads its configured default")
    void testDefaults() {
        assertThat(service.maxShortReservation()).isEqualTo(Duration.ofMinutes(120));
        assertThat(service.deposit()).isEqualByComparingTo("50.00");
        assertThat(service.terminalAllowedCapacity()).isEqualTo(12);
        assertThat(service.planPrice(PlanType.SEMESTER)).isEqualByComparingTo("60.00");
        assertThat(service.overtimeFineAmount(30)).isEqualByComparingTo("1.00");
        assertThat(service.renewalWindowDays()).isEqualTo(7);
        assertThat(service.contestWindow()).isEqualTo(Duration.ofDays(7));
        assertThat(service.allowedBikeTypes(UserGroup.STUDENT)).containsExactlyInAnyOrder(BikeType.values());
        assertThat(service.rules()).extracting(RuleResponse::key)
            .contains("max-short-reservation", "deposit", "semester-end");
    }

    @Test
    @DisplayName("A change is validated, stored and audited with the old value, the new one, the author and the time")
    void testChangeIsAudited() {
        when(users.fullNameOf("helena@uvs.example")).thenReturn("Helena Sousa");

        RuleResponse response = service.change("helena@uvs.example", "max-short-reservation", "90");

        assertThat(response.value()).isEqualTo("90");
        ArgumentCaptor<RuleOverride> stored = ArgumentCaptor.forClass(RuleOverride.class);
        verify(overrides).saveAndFlush(stored.capture());
        assertThat(stored.getValue().getValue()).isEqualTo("90");
        ArgumentCaptor<RuleChange> audited = ArgumentCaptor.forClass(RuleChange.class);
        verify(changes).save(audited.capture());
        RuleChange change = audited.getValue();
        assertThat(change.getRuleKey()).isEqualTo("max-short-reservation");
        assertThat(change.getOldValue()).isEqualTo("120");
        assertThat(change.getNewValue()).isEqualTo("90");
        assertThat(change.getChangedBy()).isEqualTo("Helena Sousa");
        assertThat(change.getChangedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("A change takes the old value from the locked override, so concurrent changes chain in the audit")
    void testChangeReadsOldValueUnderLock() {
        RuleOverride current = new RuleOverride("max-short-reservation", "90");
        when(overrides.findByIdForUpdate("max-short-reservation")).thenReturn(Optional.of(current));
        when(users.fullNameOf("helena@uvs.example")).thenReturn("Helena Sousa");

        service.change("helena@uvs.example", "max-short-reservation", "60");

        ArgumentCaptor<RuleChange> audited = ArgumentCaptor.forClass(RuleChange.class);
        verify(changes).save(audited.capture());
        assertThat(audited.getValue().getOldValue()).isEqualTo("90");
        assertThat(audited.getValue().getNewValue()).isEqualTo("60");
        assertThat(current.getValue()).isEqualTo("60");
    }

    @Test
    @DisplayName("A concurrent first change of a rule is a conflict, and its rejected change is not audited")
    void testFirstChangeRace() {
        when(overrides.findByIdForUpdate("max-short-reservation")).thenReturn(Optional.empty());
        when(overrides.saveAndFlush(any(RuleOverride.class)))
            .thenThrow(new DataIntegrityViolationException("duplicate rule override"));

        assertThatThrownBy(() -> service.change("helena@uvs.example", "max-short-reservation", "90"))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("the rule changed meanwhile, try again");
        verify(changes, never()).save(any());
    }

    @Test
    @DisplayName("An invalid value is rejected and nothing is stored or audited")
    void testInvalidChange() {
        assertThatThrownBy(() -> service.change("helena@uvs.example", "deposit", "-5"))
            .isInstanceOf(InvalidRuleValueException.class);
        verify(overrides, never()).saveAndFlush(any());
        verify(changes, never()).save(any());
    }

    @Test
    @DisplayName("An override replaces the default in the rule read by the other modules")
    void testOverride() {
        when(overrides.findById("max-short-reservation"))
            .thenReturn(Optional.of(new RuleOverride("max-short-reservation", "90")));
        when(overrides.findById("plan-price-semester"))
            .thenReturn(Optional.of(new RuleOverride("plan-price-semester", "55.00")));
        when(overrides.findById("semester-end"))
            .thenReturn(Optional.of(new RuleOverride("semester-end", "2027-03-31")));
        when(overrides.findById("renewal-window"))
            .thenReturn(Optional.of(new RuleOverride("renewal-window", "10")));
        when(overrides.findById("contest-window"))
            .thenReturn(Optional.of(new RuleOverride("contest-window", "3")));

        assertThat(service.maxShortReservation()).isEqualTo(Duration.ofMinutes(90));
        assertThat(service.planPrice(PlanType.SEMESTER)).isEqualByComparingTo("55.00");
        assertThat(service.calendar().endOf(PlanType.SEMESTER, LocalDate.parse("2026-11-20")))
            .isEqualTo(LocalDate.parse("2027-03-31"));
        assertThat(service.renewalWindowDays()).isEqualTo(10);
        assertThat(service.contestWindow()).isEqualTo(Duration.ofDays(3));
    }

    @Test
    @DisplayName("A bike type restricted to one group is seen and reserved only by that group (BR-04)")
    void testBikeTypeGroups() {
        when(overrides.findById("cargo-bike-groups"))
            .thenReturn(Optional.of(new RuleOverride("cargo-bike-groups", "STAFF")));

        assertThat(service.allowedBikeTypes(UserGroup.STUDENT)).doesNotContain(BikeType.CARGO_BIKE);
        assertThat(service.allowedBikeTypes(UserGroup.STAFF)).contains(BikeType.CARGO_BIKE);
    }
}
