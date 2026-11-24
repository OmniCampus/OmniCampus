package pt.ua.tqs.omnicampus.security;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.Keys;
import pt.ua.tqs.omnicampus.domain.Role;

@Component
public final class JwtTokenProvider {

    private final SecretKey key;
    private final long expirationMs;

    public JwtTokenProvider(
        @Value("${app.jwt.secret:omnicampus-super-secure-secret-key-that-is-at-least-256-bits-long!}") String secret,
        @Value("${app.jwt.expiration-ms:86400000}") long expirationMs
    ) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    public String generateToken(String email, Role role) {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + expirationMs);

        return Jwts.builder()
            .subject(email)
            .claim("role", role.name())
            .issuedAt(now)
            .expiration(expiryDate)
            .signWith(key)
            .compact();
    }

    public String getUsernameFromToken(String token) {
        return parseClaims(token).getSubject();
    }

    /**
     * Parses the token once and builds the authentication from it; empty when the token is invalid, expired
     * or has no known role. One parse means a token cannot expire between the check and the use.
     */
    public Optional<UsernamePasswordAuthenticationToken> authenticate(String token) {
        try {
            Claims claims = parseClaims(token);
            List<GrantedAuthority> authorities = List.of(new SimpleGrantedAuthority("ROLE_" + roleOf(claims).name()));
            return Optional.of(new UsernamePasswordAuthenticationToken(claims.getSubject(), null, authorities));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public Role getRoleFromToken(String token) {
        return roleOf(parseClaims(token));
    }

    private static Role roleOf(Claims claims) {
        String roleStr = claims.get("role", String.class);
        if (roleStr == null) {
            throw new MalformedJwtException("token has no role claim");
        }
        return Role.valueOf(roleStr);
    }

    public List<GrantedAuthority> getAuthoritiesFromToken(String token) {
        Role role = getRoleFromToken(token);
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    public boolean validateToken(String token) {
        try {
            getRoleFromToken(token); // also rejects roles that no longer exist
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    private Claims parseClaims(String token) {
        return Jwts.parser()
            .verifyWith(key)
            .build()
            .parseSignedClaims(token)
            .getPayload();
    }
}
