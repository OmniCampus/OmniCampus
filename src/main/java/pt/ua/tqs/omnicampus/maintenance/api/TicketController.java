package pt.ua.tqs.omnicampus.maintenance.api;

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

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.maintenance.application.TicketService;

@Tag(name = OpenApiConfig.TICKETS)
@RestController
@RequestMapping("/api/tickets")
public class TicketController {

    private final TicketService tickets;

    public TicketController(TicketService tickets) {
        this.tickets = tickets;
    }

    /** The caller's work list, as a technician: their assigned tickets, the nearest deadline first (SCRUM-77). */
    @GetMapping("/work-list")
    @Operation(summary = "List the caller's assigned tickets, the nearest deadline first (technician)")
    public List<TicketResponse> workList(Authentication authentication) {
        return tickets.workList(authentication.getName());
    }

    /** The operator's queue: open tickets, BREACHED and AT_RISK first (SCRUM-79, BR-30). */
    @GetMapping("/queue")
    @Operation(summary = "List the open tickets, breached and at-risk ones first (operator)")
    public List<TicketResponse> queue() {
        return tickets.queue();
    }

    /** The technicians a ticket can be assigned to (SCRUM-77, BR-31). */
    @GetMapping("/technicians")
    @Operation(summary = "List the enabled technicians, to assign a ticket to one (operator)")
    public List<TechnicianResponse> technicians() {
        return tickets.technicians();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a ticket")
    public TicketResponse get(@PathVariable String id) {
        return tickets.get(id);
    }

    /** The tickets of a bike, the latest first (SCRUM-82): what its faults opened, whatever their status. */
    @GetMapping
    @Operation(summary = "List the tickets of a bike, the latest first (operator, technician)")
    public List<TicketResponse> ofBike(@RequestParam String bikeId) {
        return tickets.ofBike(bikeId);
    }

    /** Assigns a ticket to a technician (SCRUM-77, BR-31). */
    @PatchMapping("/{id}/assignee")
    @Operation(summary = "Assign a ticket to a technician (operator)")
    public TicketResponse assign(@PathVariable String id, @Valid @RequestBody AssignTicketRequest request) {
        return tickets.assign(id, request);
    }

    /** The caller, the ticket's technician, closes it with what was done (SCRUM-78, BR-31). */
    @PatchMapping("/{id}/close")
    @Operation(summary = "Close a ticket assigned to the caller with its resolution (technician)")
    public TicketResponse close(Authentication authentication, @PathVariable String id,
                                @Valid @RequestBody CloseTicketRequest request) {
        return tickets.close(id, authentication.getName(), request);
    }

    /** Opens a maintenance ticket for a bike, with its SLA deadline (SCRUM-76). */
    @PostMapping
    @Operation(summary = "Open a maintenance ticket for a bike (operator)")
    public ResponseEntity<TicketResponse> open(@Valid @RequestBody OpenTicketRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(tickets.open(request));
    }
}
