package pt.ua.tqs.omnicampus.dto;

import pt.ua.tqs.omnicampus.domain.Role;

public record AuthResponse(
    String token,
    String type,
    String id,
    String email,
    String fullName,
    Role role
) {
    public AuthResponse(String token, String id, String email, String fullName, Role role) {
        this(token, "Bearer", id, email, fullName, role);
    }
}
