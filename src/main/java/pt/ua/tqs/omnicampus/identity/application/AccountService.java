package pt.ua.tqs.omnicampus.identity.application;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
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
        String text = query == null ? "" : query.trim();
        List<AppUser> found = text.isEmpty()
            ? users.findAll(Sort.by("email"))
            : users.findByEmailContainingIgnoreCaseOrFullNameContainingIgnoreCaseOrderByEmailAsc(text, text);
        return found.stream().filter(user -> role == null || user.getRole() == role).map(AccountResponse::of).toList();
    }

    /** Gives the account a role; the last enabled admin keeps theirs. */
    @Transactional
    public AccountResponse changeRole(String adminEmail, String userId, Role role) {
        AppUser user = find(userId);
        if (user.getRole() == role) {
            return AccountResponse.of(user);
        }
        if (role != Role.ADMIN) {
            requireAnotherEnabledAdmin(user);
        }
        String old = user.getRole().name();
        user.setRole(role);
        record(adminEmail, user, AccountChange.ROLE, old, role.name());
        return AccountResponse.of(users.save(user));
    }

    /** Enables or disables the account; the last enabled admin stays enabled. */
    @Transactional
    public AccountResponse setEnabled(String adminEmail, String userId, boolean enabled) {
        AppUser user = find(userId);
        if (user.isEnabled() == enabled) {
            return AccountResponse.of(user);
        }
        if (!enabled) {
            requireAnotherEnabledAdmin(user);
        }
        user.setEnabled(enabled);
        record(adminEmail, user, AccountChange.ENABLED, String.valueOf(!enabled), String.valueOf(enabled));
        return AccountResponse.of(users.save(user));
    }

    /** The recorded changes of an account, the oldest first. */
    @Transactional(readOnly = true)
    public List<AccountChangeResponse> changes(String userId) {
        find(userId);
        return changes.findByUserIdOrderByChangedAtAscIdAsc(userId).stream().map(AccountChangeResponse::of).toList();
    }

    /**
     * Refuses to take away the last enabled admin. The enabled admins are locked, so two admins removing each other at
     * the same time cannot both succeed.
     */
    private void requireAnotherEnabledAdmin(AppUser user) {
        if (user.getRole() != Role.ADMIN || !user.isEnabled()) {
            return;
        }
        boolean another = users.findEnabledAdminsForUpdate().stream().anyMatch(admin -> !admin.getId().equals(user.getId()));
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

    private AppUser find(String userId) {
        return users.findById(userId).orElseThrow(() -> new ResourceNotFoundException(USER_NOT_FOUND));
    }
}
