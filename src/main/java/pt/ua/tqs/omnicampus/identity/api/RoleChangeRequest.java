package pt.ua.tqs.omnicampus.identity.api;

import jakarta.validation.constraints.NotNull;
import pt.ua.tqs.omnicampus.domain.Role;

/** The new role of an account (SCRUM-69). */
public record RoleChangeRequest(@NotNull Role role) {
}
