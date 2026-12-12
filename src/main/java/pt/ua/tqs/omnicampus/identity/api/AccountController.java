package pt.ua.tqs.omnicampus.identity.api;

import java.util.List;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.identity.application.AccountService;

/** Account management by the platform admin (SCRUM-69, BR-02). */
@Tag(name = OpenApiConfig.ACCOUNTS)
@RestController
@RequestMapping("/api/users")
public class AccountController {

    private final AccountService accounts;

    public AccountController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping
    @Operation(summary = "Search accounts by name or email, optionally of one role (admin)")
    public List<AccountResponse> search(@RequestParam(required = false) String query,
                                        @RequestParam(required = false) Role role) {
        return accounts.search(query, role);
    }

    @PatchMapping("/{id}/role")
    @Operation(summary = "Change the role of an account (admin)")
    public AccountResponse changeRole(Authentication authentication, @PathVariable String id,
                                      @Valid @RequestBody RoleChangeRequest request) {
        return accounts.changeRole(authentication.getName(), id, request.role());
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Enable or disable an account (admin)")
    public AccountResponse setEnabled(Authentication authentication, @PathVariable String id,
                                      @Valid @RequestBody StatusChangeRequest request) {
        return accounts.setEnabled(authentication.getName(), id, request.enabled());
    }

    @GetMapping("/{id}/changes")
    @Operation(summary = "List the recorded role and status changes of an account, the oldest first (admin)")
    public List<AccountChangeResponse> changes(@PathVariable String id) {
        return accounts.changes(id);
    }
}
