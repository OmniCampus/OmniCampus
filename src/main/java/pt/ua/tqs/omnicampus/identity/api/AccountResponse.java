package pt.ua.tqs.omnicampus.identity.api;

import java.time.Instant;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;

/** An account as the admin sees it (SCRUM-69): who it is, its role and whether it is enabled. */
public record AccountResponse(String id, String email, String fullName, Role role, boolean enabled, Instant createdAt) {

    public static AccountResponse of(AppUser user) {
        return new AccountResponse(user.getId(), user.getEmail(), user.getFullName(), user.getRole(), user.isEnabled(),
            user.getCreatedAt());
    }
}
