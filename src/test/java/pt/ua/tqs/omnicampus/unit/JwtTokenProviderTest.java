package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

class JwtTokenProviderTest {

    private JwtTokenProvider tokenProvider;
    private static final String SECRET = "0123456789012345678901234567890123456789012345678901234567890123";

    @BeforeEach
    void setUp() {
        tokenProvider = new JwtTokenProvider(SECRET, 3600000L);
    }

    @Test
    @DisplayName("Generates valid token and extracts subject and role")
    void testGenerateAndParseToken() {
        String token = tokenProvider.generateToken("user@ua.pt", Role.ROLE_ADMIN);

        assertThat(token).isNotBlank();
        assertThat(tokenProvider.validateToken(token)).isTrue();
        assertThat(tokenProvider.getUsernameFromToken(token)).isEqualTo("user@ua.pt");
        assertThat(tokenProvider.getRoleFromToken(token)).isEqualTo(Role.ROLE_ADMIN);
        assertThat(tokenProvider.getAuthoritiesFromToken(token))
            .extracting("authority")
            .containsExactly("ROLE_ADMIN");
    }

    @Test
    @DisplayName("End user role keeps the ROLE_ prefix required by hasRole")
    void testEndUserAuthority() {
        String token = tokenProvider.generateToken("user@uvs.example", Role.END_USER);

        assertThat(tokenProvider.getAuthoritiesFromToken(token))
            .extracting("authority")
            .containsExactly("ROLE_END_USER");
    }

    @Test
    @DisplayName("Invalid token fails validation")
    void testInvalidToken() {
        assertThat(tokenProvider.validateToken("invalid.token.signature")).isFalse();
    }

    @Test
    @DisplayName("A signed token whose role no longer exists, or that has no role, fails validation")
    void testUnknownOrMissingRoleIsInvalid() {
        var key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        String oldRole = Jwts.builder().subject("user@ua.pt").claim("role", "ROLE_USER").signWith(key).compact();
        String noRole = Jwts.builder().subject("user@ua.pt").signWith(key).compact();

        assertThat(tokenProvider.validateToken(oldRole)).isFalse();
        assertThat(tokenProvider.validateToken(noRole)).isFalse();
    }
}
