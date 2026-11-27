package pt.ua.tqs.omnicampus.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.dto.TerminalRequest;
import pt.ua.tqs.omnicampus.dto.TerminalResponse;
import pt.ua.tqs.omnicampus.service.TerminalService;

@RestController
@RequestMapping("/api/terminals")
public class TerminalController {

    private final TerminalService terminalService;

    public TerminalController(TerminalService terminalService) {
        this.terminalService = terminalService;
    }

    @PostMapping
    public ResponseEntity<TerminalResponse> register(@Valid @RequestBody TerminalRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(terminalService.register(request));
    }

    @GetMapping
    public List<TerminalResponse> list(Authentication authentication,
            @RequestParam(required = false) BikeType type) {
        boolean staff = authentication.getAuthorities().stream()
            .anyMatch(a -> "ROLE_OPERATOR".equals(a.getAuthority()) || "ROLE_ADMIN".equals(a.getAuthority()));
        return terminalService.list(staff, type);
    }

    @PatchMapping("/{id}/deactivate")
    public TerminalResponse deactivate(@PathVariable String id) {
        return terminalService.deactivate(id);
    }
}
