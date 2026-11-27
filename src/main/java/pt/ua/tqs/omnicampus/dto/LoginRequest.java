package pt.ua.tqs.omnicampus.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
    @NotBlank @Email String email,
    @NotBlank String password
) {
    // Trim before validation runs, so a padded email is not rejected as malformed.
    public LoginRequest {
        email = email == null ? null : email.trim();
    }
}
