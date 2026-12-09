package pt.ua.tqs.omnicampus.controller;

import java.util.List;

import org.springdoc.core.annotations.ParameterObject;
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

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.dto.NearestTerminalQuery;
import pt.ua.tqs.omnicampus.dto.NearestTerminalResponse;
import pt.ua.tqs.omnicampus.dto.TerminalDetailsResponse;
import pt.ua.tqs.omnicampus.dto.TerminalRequest;
import pt.ua.tqs.omnicampus.dto.TerminalResponse;
import pt.ua.tqs.omnicampus.security.CurrentUser;
import pt.ua.tqs.omnicampus.service.TerminalService;

@Tag(name = OpenApiConfig.TERMINALS)
@RestController
@RequestMapping("/api/terminals")
public class TerminalController {

    private final TerminalService terminalService;

    public TerminalController(TerminalService terminalService) {
        this.terminalService = terminalService;
    }

    @PostMapping
    @Operation(summary = "Register a terminal (operator)")
    public ResponseEntity<TerminalResponse> register(@Valid @RequestBody TerminalRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(terminalService.register(request));
    }

    @GetMapping
    @Operation(summary = "List terminals with their availability and free docks")
    public List<TerminalResponse> list(Authentication authentication,
            @RequestParam(required = false) BikeType type) {
        return terminalService.list(CurrentUser.roleOf(authentication), authentication.getName(), type);
    }

    /**
     * The terminals nearest to the caller's location, or to a terminal they choose when they do not share it, with an
     * available bike of a type or with a free dock (SCRUM-44).
     */
    @GetMapping("/nearest")
    @Operation(summary = "List the active terminals nearest to a location or a terminal, with a bike or a free dock")
    public List<NearestTerminalResponse> nearest(@Valid @ParameterObject NearestTerminalQuery query,
                                                 Authentication authentication) {
        return terminalService.nearest(authentication.getName(), query);
    }

    @PatchMapping("/{id}/deactivate")
    @Operation(summary = "Deactivate an empty terminal (operator)")
    public TerminalResponse deactivate(@PathVariable String id) {
        return terminalService.deactivate(id);
    }

    /** A terminal with its free docks and its bikes, each available or charging (SCRUM-43). */
    @GetMapping("/{id}")
    @Operation(summary = "Get a terminal with its free docks and the bikes in its docks")
    public TerminalDetailsResponse details(Authentication authentication, @PathVariable String id) {
        return terminalService.details(CurrentUser.roleOf(authentication), authentication.getName(), id);
    }
}
