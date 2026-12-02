package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import pt.ua.tqs.omnicampus.config.DemoAccountsSeeder;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;

class DemoAccountsSeederTest {

    private static final String PASSWORD = "demo-password-1";

    private final AppUserRepository users = mock(AppUserRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);

    private List<AppUser> seed(String password) {
        when(encoder.encode(anyString())).thenReturn("hashed");
        new DemoAccountsSeeder(users, encoder, password).run(null);
        ArgumentCaptor<AppUser> saved = ArgumentCaptor.forClass(AppUser.class);
        verify(users, times(DemoAccountsSeeder.ACCOUNTS.size())).save(saved.capture());
        return saved.getAllValues();
    }

    @Test
    @DisplayName("One demo account per staff role, plus two end users, with the configured password hashed")
    void testOneAccountPerRole() {
        List<AppUser> accounts = seed(PASSWORD);

        assertThat(accounts).extracting(AppUser::getRole).contains(Role.values());
        assertThat(accounts).filteredOn(u -> u.getRole() == Role.END_USER).hasSize(2);
        assertThat(accounts).extracting(AppUser::getPasswordHash).containsOnly("hashed");
        assertThat(accounts).allSatisfy(u -> {
            assertThat(u.getEmail()).isLowerCase().endsWith("@uvs.example");
            assertThat(u.isEnabled()).isTrue();
        });
        verify(encoder).encode(PASSWORD);
    }

    @Test
    @DisplayName("An account that already exists is left as it is, so the seed can run on every start")
    void testExistingAccountsKept() {
        when(users.existsByEmail(anyString())).thenReturn(true);

        new DemoAccountsSeeder(users, encoder, PASSWORD).run(null);

        verify(users, never()).save(any());
    }

    @ParameterizedTest(name = "password \"{0}\" -> no accounts")
    @DisplayName("Without DEMO_PASSWORD no account is created, and the platform still starts")
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void testNoPasswordNoAccounts(String password) {
        new DemoAccountsSeeder(users, encoder, password).run(null);

        verify(users, never()).save(any());
        verify(encoder, never()).encode(anyString());
    }

    @ParameterizedTest(name = "{0} characters -> refused")
    @DisplayName("A DEMO_PASSWORD shorter than the registration minimum of 8 characters is refused at start-up")
    @ValueSource(ints = {1, 7})
    void testShortPasswordRefused(int length) {
        DemoAccountsSeeder seeder = new DemoAccountsSeeder(users, encoder, "x".repeat(length));

        assertThatThrownBy(() -> seeder.run(null))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("DEMO_PASSWORD");
        verify(users, never()).save(any());
    }

    @Test
    @DisplayName("A DEMO_PASSWORD of exactly 8 characters is accepted")
    void testMinimumPasswordAccepted() {
        assertThat(seed("x".repeat(8))).hasSize(DemoAccountsSeeder.ACCOUNTS.size());
    }
}
