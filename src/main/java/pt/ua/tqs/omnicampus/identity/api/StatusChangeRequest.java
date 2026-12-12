package pt.ua.tqs.omnicampus.identity.api;

import jakarta.validation.constraints.NotNull;

/** Whether the account is enabled (SCRUM-69); a disabled account cannot log in and its tokens are refused. */
public record StatusChangeRequest(@NotNull Boolean enabled) {
}
