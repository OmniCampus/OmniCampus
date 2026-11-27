package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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
        String token = tokenProvider.generateToken("user@ua.pt", Role.ADMIN);

        assertThat(token).isNotBlank();
        assertThat(tokenProvider.validateToken(token)).isTrue();
        assertThat(tokenProvider.getUsernameFromToken(token)).isEqualTo("user@ua.pt");
        assertThat(tokenProvider.getRoleFromToken(token)).isEqualTo(Role.ADMIN);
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
    @DisplayName("A token carrying a role that no longer exists is invalid")
    void testUnknownRoleIsInvalid() {
        javax.crypto.SecretKey key = io.jsonwebtoken.security.Keys.hmacShaKeyFor(
            SECRET.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String token = io.jsonwebtoken.Jwts.builder()
            .subject("user@uvs.example")
            .claim("role", "ROLE_OPERATOR")
            .signWith(key)
            .compact();

        assertThat(tokenProvider.validateToken(token)).isFalse();
    }

    @Test
    @DisplayName("A signed token without a role claim is invalid")
    void testMissingRoleIsInvalid() {
        javax.crypto.SecretKey key = io.jsonwebtoken.security.Keys.hmacShaKeyFor(
            SECRET.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String token = io.jsonwebtoken.Jwts.builder()
            .subject("user@uvs.example")
            .signWith(key)
            .compact();

        assertThat(tokenProvider.validateToken(token)).isFalse();
    }

    @Test
    @DisplayName("authenticate builds the subject and authority from one parse of a valid token")
    void testAuthenticateValidToken() {
        String token = tokenProvider.generateToken("op@ua.pt", Role.OPERATOR);

        assertThat(tokenProvider.authenticate(token)).hasValueSatisfying(authentication -> {
            assertThat(authentication.getName()).isEqualTo("op@ua.pt");
            assertThat(authentication.getAuthorities()).extracting("authority").containsExactly("ROLE_OPERATOR");
        });
    }

    @Test
    @DisplayName("authenticate returns nothing for an expired token instead of throwing")
    void testAuthenticateExpiredToken() {
        String expired = new JwtTokenProvider(SECRET, -1000L).generateToken("op@ua.pt", Role.OPERATOR);

        assertThat(tokenProvider.authenticate(expired)).isEmpty();
    }
}
