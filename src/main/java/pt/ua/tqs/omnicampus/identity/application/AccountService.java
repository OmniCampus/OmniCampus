package pt.ua.tqs.omnicampus.identity.application;

import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.identity.api.AccountChangeResponse;
import pt.ua.tqs.omnicampus.identity.api.AccountResponse;
import pt.ua.tqs.omnicampus.identity.domain.AccountChange;
import pt.ua.tqs.omnicampus.identity.infrastructure.AccountChangeRepository;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;

/**
 * Accounts as the platform admin manages them (SCRUM-69, BR-02): their role and whether they are enabled. There is
 * always at least one enabled admin, and every change is recorded with who made it and when.
 */
@Service
public class AccountService {

    public static final String LAST_ADMIN = "there must be at least one enabled admin";
    public static final String USER_NOT_FOUND = "user not found";

    private static final Logger LOG = LoggerFactory.getLogger(AccountService.class);

    private final AppUserRepository users;
    private final AccountChangeRepository changes;
    private final Clock clock;

    public AccountService(AppUserRepository users, AccountChangeRepository changes, Clock clock) {
        this.users = users;
        this.changes = changes;
        this.clock = clock;
    }

    /** The accounts whose email or name contains the query, case ignored, of the role if one is given, by email. */
    @Transactional(readOnly = true)
    public List<AccountResponse> search(String query, Role role) {
        String text = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        // % and _ in the query are the characters themselves, not wildcards.
        String literal = text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        Set<Role> roles = role == null ? EnumSet.allOf(Role.class) : EnumSet.of(role);
        return users.search("%" + literal + "%", roles).stream().map(AccountResponse::of).toList();
    }

    /** Gives the account a role; the last enabled admin keeps theirs. */
    @Transactional
    public AccountResponse changeRole(String adminEmail, String userId, Role role) {
        List<AppUser> admins = users.findEnabledAdminsForUpdate();
        AppUser user = lock(userId);
        if (user.getRole() == role) {
            return AccountResponse.of(user);
        }
        if (role != Role.ADMIN) {
            requireAnotherEnabledAdmin(user, admins);
        }
        String old = user.getRole().name();
        user.setRole(role);
        record(adminEmail, user, AccountChange.ROLE, old, role.name());
        return AccountResponse.of(users.save(user));
    }

    /** Enables or disables the account; the last enabled admin stays enabled. */
    @Transactional
    public AccountResponse setEnabled(String adminEmail, String userId, boolean enabled) {
        List<AppUser> admins = users.findEnabledAdminsForUpdate();
        AppUser user = lock(userId);
        if (user.isEnabled() == enabled) {
            return AccountResponse.of(user);
        }
        if (!enabled) {
            requireAnotherEnabledAdmin(user, admins);
        }
        user.setEnabled(enabled);
        record(adminEmail, user, AccountChange.ENABLED, String.valueOf(!enabled), String.valueOf(enabled));
        return AccountResponse.of(users.save(user));
    }

    /** The recorded changes of an account, the oldest first. */
    @Transactional(readOnly = true)
    public List<AccountChangeResponse> changes(String userId) {
        find(userId);
        List<AccountChange> recorded = changes.findByUserIdOrderByChangedAtAscIdAsc(userId);
        Map<String, String> names = users.findAllById(recorded.stream().map(AccountChange::getChangedBy).distinct().toList())
            .stream().collect(Collectors.toMap(AppUser::getId, AppUser::getFullName));
        return recorded.stream().map(each -> AccountChangeResponse.of(each, names.get(each.getChangedBy()))).toList();
    }

    /** Refuses to take away the last enabled admin. */
    private static void requireAnotherEnabledAdmin(AppUser user, List<AppUser> admins) {
        if (user.getRole() != Role.ADMIN || !user.isEnabled()) {
            return;
        }
        boolean another = admins.stream().anyMatch(admin -> !admin.getId().equals(user.getId()));
        if (!another) {
            throw new BusinessRuleViolationException(LAST_ADMIN);
        }
    }

    private void record(String adminEmail, AppUser user, String field, String oldValue, String newValue) {
        String adminId = users.findByEmail(adminEmail).map(AppUser::getId)
            .orElseThrow(() -> new ResourceNotFoundException(USER_NOT_FOUND));
        changes.save(new AccountChange(UUID.randomUUID().toString(), user.getId(), field, oldValue, newValue, adminId,
            clock.instant()));
        LOG.info("admin {} changed {} of user {} from {} to {}", adminId, field, user.getId(), oldValue, newValue);
    }

    /**
     * The account to change, locked so that two changes of one account follow each other and each records the value it
     * really replaced. Every change locks the enabled admins first and the account after them: in that one order, two
     * admins removing each other at the same time cannot both succeed, and neither waits for the other for ever.
     */
    private AppUser lock(String userId) {
        return users.findByIdForUpdate(userId).orElseThrow(() -> new ResourceNotFoundException(USER_NOT_FOUND));
    }

    private AppUser find(String userId) {
        return users.findById(userId).orElseThrow(() -> new ResourceNotFoundException(USER_NOT_FOUND));
    }
}
