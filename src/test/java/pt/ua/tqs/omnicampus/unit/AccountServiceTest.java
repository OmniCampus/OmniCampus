package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.identity.api.AccountResponse;
import pt.ua.tqs.omnicampus.identity.application.AccountService;
import pt.ua.tqs.omnicampus.identity.domain.AccountChange;
import pt.ua.tqs.omnicampus.identity.infrastructure.AccountChangeRepository;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;

/** SCRUM-69, BR-02: role and status changes, the last enabled admin, and the record of every change. */
class AccountServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    private static final String ADMIN_EMAIL = "admin@uvs.example";

    private final AppUserRepository users = mock(AppUserRepository.class);
    private final AccountChangeRepository changes = mock(AccountChangeRepository.class);
    private final AccountService service = new AccountService(users, changes, Clock.fixed(NOW, ZoneOffset.UTC));

    private final AppUser me = new AppUser("a-1", ADMIN_EMAIL, "hash", "Admin", Role.ADMIN);

    @BeforeEach
    void setUp() {
        when(users.findByEmail(ADMIN_EMAIL)).thenReturn(Optional.of(me));
        when(users.findByIdForUpdate("a-1")).thenReturn(Optional.of(me));
        when(users.save(any(AppUser.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    /** {@code count} enabled admins in all, the caller included. */
    private void enabledAdmins(int count) {
        List<AppUser> admins = new ArrayList<>(List.of(me));
        for (int i = 1; i < count; i++) {
            admins.add(new AppUser("a-" + (i + 1), "admin" + i + "@uvs.example", "hash", "Admin", Role.ADMIN));
        }
        when(users.findEnabledAdminsForUpdate()).thenReturn(admins);
    }

    private AppUser stored(String id, Role role) {
        AppUser user = new AppUser(id, id + "@uvs.example", "hash", "User", role);
        when(users.findByIdForUpdate(id)).thenReturn(Optional.of(user));
        return user;
    }

    @ParameterizedTest(name = "{0} enabled admins -> demoting one allowed: {1}")
    @DisplayName("An enabled admin is demoted only while another enabled admin is left")
    @CsvSource({"1, false", "2, true", "3, true"})
    void testDemoteAdmin(int admins, boolean allowed) {
        enabledAdmins(admins);

        if (allowed) {
            assertThat(service.changeRole(ADMIN_EMAIL, "a-1", Role.OPERATOR).role()).isEqualTo(Role.OPERATOR);
        } else {
            assertThatThrownBy(() -> service.changeRole(ADMIN_EMAIL, "a-1", Role.OPERATOR))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("there must be at least one enabled admin");
            assertThat(me.getRole()).isEqualTo(Role.ADMIN);
            verify(changes, never()).save(any(AccountChange.class));
        }
    }

    @ParameterizedTest(name = "{0} enabled admins -> disabling one allowed: {1}")
    @DisplayName("An enabled admin is disabled only while another enabled admin is left")
    @CsvSource({"1, false", "2, true"})
    void testDisableAdmin(int admins, boolean allowed) {
        enabledAdmins(admins);

        if (allowed) {
            assertThat(service.setEnabled(ADMIN_EMAIL, "a-1", false).enabled()).isFalse();
        } else {
            assertThatThrownBy(() -> service.setEnabled(ADMIN_EMAIL, "a-1", false))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("there must be at least one enabled admin");
            assertThat(me.isEnabled()).isTrue();
        }
    }

    @Test
    @DisplayName("Keeping the last admin an admin, or promoting and disabling other users, needs no other admin")
    void testChangesThatKeepAnAdmin() {
        enabledAdmins(1);
        stored("u-1", Role.END_USER);
        stored("u-2", Role.TECHNICIAN);

        assertThat(service.changeRole(ADMIN_EMAIL, "a-1", Role.ADMIN).role()).isEqualTo(Role.ADMIN);
        assertThat(service.setEnabled(ADMIN_EMAIL, "a-1", true).enabled()).isTrue();
        assertThat(service.changeRole(ADMIN_EMAIL, "u-1", Role.CLIENT_MANAGER).role()).isEqualTo(Role.CLIENT_MANAGER);
        assertThat(service.setEnabled(ADMIN_EMAIL, "u-2", false).enabled()).isFalse();
    }

    @Test
    @DisplayName("A disabled admin is demoted even when another admin is the only enabled one")
    void testDemoteDisabledAdmin() {
        enabledAdmins(1);
        AppUser disabled = stored("a-9", Role.ADMIN);
        disabled.setEnabled(false);

        assertThat(service.changeRole(ADMIN_EMAIL, "a-9", Role.END_USER).role()).isEqualTo(Role.END_USER);
    }

    @Test
    @DisplayName("Each change records the field, the old and new value, who made it and when")
    void testRecord() {
        stored("u-1", Role.END_USER);

        service.changeRole(ADMIN_EMAIL, "u-1", Role.TECHNICIAN);
        service.setEnabled(ADMIN_EMAIL, "u-1", false);

        ArgumentCaptor<AccountChange> saved = ArgumentCaptor.forClass(AccountChange.class);
        verify(changes, times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(AccountChange::getField, AccountChange::getOldValue,
                AccountChange::getNewValue, AccountChange::getUserId, AccountChange::getChangedBy,
                AccountChange::getChangedAt)
            .containsExactly(
                tuple("ROLE", "END_USER", "TECHNICIAN", "u-1", "a-1", NOW),
                tuple("ENABLED", "true", "false", "u-1", "a-1", NOW));
    }

    @Test
    @DisplayName("Setting the value an account already has changes nothing and records nothing")
    void testNoChange() {
        stored("u-1", Role.END_USER);

        AccountResponse same = service.changeRole(ADMIN_EMAIL, "u-1", Role.END_USER);
        service.setEnabled(ADMIN_EMAIL, "u-1", true);

        assertThat(same.role()).isEqualTo(Role.END_USER);
        verify(changes, never()).save(any(AccountChange.class));
        verify(users, never()).save(any(AppUser.class));
    }

    @Test
    @DisplayName("An unknown account is not found")
    void testUnknown() {
        when(users.findByIdForUpdate("nope")).thenReturn(Optional.empty());
        when(users.findById("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.changeRole(ADMIN_EMAIL, "nope", Role.OPERATOR))
            .isInstanceOf(ResourceNotFoundException.class).hasMessage("user not found");
        assertThatThrownBy(() -> service.changes("nope"))
            .isInstanceOf(ResourceNotFoundException.class).hasMessage("user not found");
    }

    @Test
    @DisplayName("The search asks for the text anywhere, case ignored, and for the role, or every role if none is given")
    void testSearch() {
        when(users.search("%uvs%", EnumSet.allOf(Role.class))).thenReturn(List.of(me));
        AppUser technician = new AppUser("t-1", "tech@uvs.example", "hash", "Tech", Role.TECHNICIAN);
        when(users.search("%uvs%", EnumSet.of(Role.TECHNICIAN))).thenReturn(List.of(technician));
        when(users.search("%%", EnumSet.allOf(Role.class))).thenReturn(List.of(me, technician));

        assertThat(service.search("  UVS ", null)).extracting(AccountResponse::id).containsExactly("a-1");
        assertThat(service.search("uvs", Role.TECHNICIAN)).extracting(AccountResponse::id).containsExactly("t-1");
        assertThat(service.search(null, null)).extracting(AccountResponse::id).containsExactly("a-1", "t-1");
    }

    @Test
    @DisplayName("The enabled admins are locked before the account, always in that order")
    void testLockOrder() {
        stored("u-1", Role.END_USER);

        service.changeRole(ADMIN_EMAIL, "u-1", Role.TECHNICIAN);
        service.setEnabled(ADMIN_EMAIL, "u-1", false);

        InOrder order = inOrder(users);
        order.verify(users).findEnabledAdminsForUpdate();
        order.verify(users).findByIdForUpdate("u-1");
        order.verify(users).findEnabledAdminsForUpdate();
        order.verify(users).findByIdForUpdate("u-1");
    }
}
