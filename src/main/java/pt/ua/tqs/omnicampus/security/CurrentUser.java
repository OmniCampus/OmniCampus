package pt.ua.tqs.omnicampus.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

import pt.ua.tqs.omnicampus.domain.Role;

/** The signed-in user as the services see it, so they do not depend on Spring Security. */
public final class CurrentUser {

    private CurrentUser() {
    }

    /** The role of the signed-in user; the JWT filter gives every authentication exactly one role authority. */
    public static Role roleOf(Authentication authentication) {
        return authentication.getAuthorities().stream()
            .map(GrantedAuthority::getAuthority)
            .map(Role::ofAuthority)
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("an authenticated user has a role"));
    }
}
