package pt.ua.tqs.omnicampus.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
    @NotBlank @Email @Size(max = 255, message = "must have at most 255 characters") String email,
    // shortcut: BCrypt's limit is 72 bytes, so a password of non-ASCII characters can still pass this and fail with a 500;
    // count UTF-8 bytes if non-ASCII passwords become common
    @NotBlank @Size(min = 8, message = "must have at least 8 characters")
    @Size(max = 72, message = "must have at most 72 characters") String password,
    @NotBlank @Size(max = 255, message = "must have at most 255 characters") String fullName
) {
    // Trim before validation runs, so a padded email is not rejected as malformed.
    public RegisterRequest {
        email = email == null ? null : email.trim();
    }
}
