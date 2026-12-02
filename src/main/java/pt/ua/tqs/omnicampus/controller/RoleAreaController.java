package pt.ua.tqs.omnicampus.controller;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Hidden;

/**
 * Placeholders of the client-manager and admin areas, kept only so that role-based access (SCRUM-66) can be checked on
 * them: no story has given these areas an endpoint yet. Remove each one when its area gets a real endpoint, the
 * priority-claim decisions (SCRUM-67) and the account management (SCRUM-69). Not part of the documented API.
 */
@Hidden
@RestController
@RequestMapping("/api")
public class RoleAreaController {

    @GetMapping("/client/overview")
    public Map<String, String> clientOverview() {
        return Map.of("scope", "CLIENT_MANAGER", "message", "Client overview");
    }

    @GetMapping("/admin/dashboard")
    public Map<String, String> adminDashboard() {
        return Map.of("scope", "ADMIN_ONLY", "message", "Welcome Admin");
    }
}
