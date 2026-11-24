package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import pt.ua.tqs.omnicampus.domain.EmailAlreadyInUseException;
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
}
