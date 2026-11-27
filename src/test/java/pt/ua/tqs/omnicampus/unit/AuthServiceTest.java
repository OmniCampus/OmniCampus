package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.EmailAlreadyInUseException;
import pt.ua.tqs.omnicampus.domain.EmailDomainNotAllowedException;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.dto.AuthResponse;
import pt.ua.tqs.omnicampus.dto.LoginRequest;
import pt.ua.tqs.omnicampus.dto.RegisterRequest;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;
import pt.ua.tqs.omnicampus.service.AuthService;

class AuthServiceTest {

    private final AppUserRepository users = mock(AppUserRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final JwtTokenProvider tokens = mock(JwtTokenProvider.class);
    private final AuthService service = new AuthService(users, encoder, tokens, "uvs.example");

    private static RegisterRequest request(String email) {
        return new RegisterRequest(email, "securepassword123", "Ines Carvalho");
    }

    @Test
    @DisplayName("Losing a concurrent registration race on the email constraint is reported as already in use")
    void testEmailRaceIsConflict() {
        when(users.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("x",
            new RuntimeException("duplicate key value violates unique constraint \"app_users_email_key\"")));

        assertThatThrownBy(() -> service.register(request("ines@uvs.example")))
            .isInstanceOf(EmailAlreadyInUseException.class);
    }

    @Test
    @DisplayName("Any other integrity violation on registration is not disguised as a duplicate email")
    void testOtherViolationIsRethrown() {
        when(users.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("x",
            new RuntimeException("duplicate key value violates unique constraint \"app_users_pkey\"")));

        assertThatThrownBy(() -> service.register(request("ines@uvs.example")))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("BR-01: an allowed domain in upper case is accepted and the email is stored in lower case")
    void testUpperCaseDomainAccepted() {
        AuthResponse response = service.register(request("Ines@UVS.EXAMPLE"));

        assertThat(response.email()).isEqualTo("ines@uvs.example");
        verify(users).saveAndFlush(any());
    }

    @Test
    @DisplayName("BR-01: the domain is what follows the last @, so a quoted local part with an @ is accepted")
    void testQuotedLocalPartWithAt() {
        assertThat(service.register(request("\"a@b\"@uvs.example")).email()).isEqualTo("\"a@b\"@uvs.example");
    }

    @ParameterizedTest(name = "{0} is accepted")
    @DisplayName("BR-01: every domain of a comma-separated list is allowed (the application default)")
    @ValueSource(strings = {"ines@uvs.example", "ines@ua.pt"})
    void testDomainListAccepted(String email) {
        AuthService twoDomains = new AuthService(users, encoder, tokens, "uvs.example, UA.pt");

        assertThat(twoDomains.register(request(email)).email()).isEqualTo(email);
    }

    @ParameterizedTest(name = "{0} is rejected")
    @DisplayName("BR-01: a subdomain, the parent domain or a look-alike of the allowed domain is rejected")
    @ValueSource(strings = {"ines@mail.uvs.example", "ines@example", "ines@uvs.example.org", "ines@xuvs.example"})
    void testOtherDomainsRejected(String email) {
        assertThatThrownBy(() -> service.register(request(email)))
            .isInstanceOf(EmailDomainNotAllowedException.class)
            .hasMessage("email domain not allowed");
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("BR-01: an existing email outside the allowed domain is reported as already in use")
    void testDuplicateTakesPrecedenceOverDomain() {
        when(users.existsByEmail("legacy@ua.pt")).thenReturn(true);

        assertThatThrownBy(() -> service.register(request("legacy@ua.pt")))
            .isInstanceOf(EmailAlreadyInUseException.class)
            .hasMessage("email already in use");
        verify(users, never()).saveAndFlush(any());
    }

    private void storedUser(boolean enabled) {
        AppUser user = new AppUser("u-1", "ines@uvs.example", "hash", "Ines Carvalho", Role.END_USER);
        user.setEnabled(enabled);
        when(users.findByEmail("ines@uvs.example")).thenReturn(Optional.of(user));
    }

    private void assertInvalidCredentials(String email, String password) {
        assertThatThrownBy(() -> service.login(new LoginRequest(email, password)))
            .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
                assertThat(e.getReason()).isEqualTo("invalid credentials");
            });
        verify(tokens, never()).generateToken(any(), any());
    }

    @Test
    @DisplayName("Login with the correct password of an enabled account returns a token for the account's role")
    void testLoginSucceeds() {
        storedUser(true);
        when(encoder.matches("securepassword123", "hash")).thenReturn(true);
        when(tokens.generateToken("ines@uvs.example", Role.END_USER)).thenReturn("jwt");

        AuthResponse response = service.login(new LoginRequest(" Ines@UVS.example ", "securepassword123"));

        assertThat(response.token()).isEqualTo("jwt");
        assertThat(response.role()).isEqualTo(Role.END_USER);
    }

    @Test
    @DisplayName("Login with a wrong password is rejected with the generic message")
    void testLoginWrongPassword() {
        storedUser(true);
        when(encoder.matches("not-the-password", "hash")).thenReturn(false);

        assertInvalidCredentials("ines@uvs.example", "not-the-password");
    }

    @Test
    @DisplayName("Login to a disabled account is rejected even with the correct password")
    void testLoginDisabledAccount() {
        storedUser(false);
        when(encoder.matches("securepassword123", "hash")).thenReturn(true);

        assertInvalidCredentials("ines@uvs.example", "securepassword123");
    }

    @Test
    @DisplayName("Login with an unknown email is rejected with the same generic message and still checks a password hash")
    void testLoginUnknownEmail() {
        when(users.findByEmail("nobody@uvs.example")).thenReturn(Optional.empty());

        assertInvalidCredentials("nobody@uvs.example", "securepassword123");
        // The password is still hashed, so an unknown email takes as long as a wrong password.
        verify(encoder).matches(any(), any());
    }

    @Test
    @DisplayName("BR-01: a blank entry in the domain list (trailing comma) does not allow an empty domain")
    void testBlankDomainEntryIgnored() {
        AuthService trailingComma = new AuthService(users, encoder, tokens, "uvs.example,");

        assertThatThrownBy(() -> trailingComma.register(request("ines@")))
            .isInstanceOf(EmailDomainNotAllowedException.class);
    }

    @Test
    @DisplayName("BR-01: a domain list with no domain fails at startup instead of rejecting every registration")
    void testEmptyDomainListFailsFast() {
        AuthService noDomain = new AuthService(users, encoder, tokens, " , ");

        assertThatThrownBy(noDomain::checkAllowedDomains)
            .isInstanceOf(IllegalStateException.class);
    }
}
