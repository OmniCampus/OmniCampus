package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;

class AppUserTest {

    @Test
    @DisplayName("AppUser getters and setters work properly")
    void testAppUserEntity() {
        AppUser user = new AppUser("u-1", "user@ua.pt", "hash123", "Test User", Role.ROLE_USER);

        assertThat(user.getId()).isEqualTo("u-1");
        assertThat(user.getEmail()).isEqualTo("user@ua.pt");
        assertThat(user.getPasswordHash()).isEqualTo("hash123");
        assertThat(user.getFullName()).isEqualTo("Test User");
        assertThat(user.getRole()).isEqualTo(Role.ROLE_USER);
        assertThat(user.isEnabled()).isTrue();
        assertThat(user.getCreatedAt()).isNotNull();

        user.setId("u-2");
        user.setEmail("admin@ua.pt");
        user.setPasswordHash("newHash");
        user.setFullName("Admin User");
        user.setRole(Role.ROLE_ADMIN);
        user.setEnabled(false);
        Instant now = Instant.now();
        user.setCreatedAt(now);

        assertThat(user.getId()).isEqualTo("u-2");
        assertThat(user.getEmail()).isEqualTo("admin@ua.pt");
        assertThat(user.getPasswordHash()).isEqualTo("newHash");
        assertThat(user.getFullName()).isEqualTo("Admin User");
        assertThat(user.getRole()).isEqualTo(Role.ROLE_ADMIN);
        assertThat(user.isEnabled()).isFalse();
        assertThat(user.getCreatedAt()).isEqualTo(now);
    }
}
