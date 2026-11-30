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
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import pt.ua.tqs.omnicampus.maintenance.application.TicketService;

@RestController
@RequestMapping("/api/tickets")
public class TicketController {

    private final TicketService tickets;

    public TicketController(TicketService tickets) {
        this.tickets = tickets;
    }

    /** The caller's work list, as a technician: their assigned tickets, the nearest deadline first (SCRUM-77). */
    @GetMapping("/work-list")
    public List<TicketResponse> workList(Authentication authentication) {
        return tickets.workList(authentication.getName());
    }

    @GetMapping("/{id}")
    public TicketResponse get(@PathVariable String id) {
        return tickets.get(id);
    }

    /** Assigns a ticket to a technician (SCRUM-77, BR-31). */
    @PatchMapping("/{id}/assignee")
    public TicketResponse assign(@PathVariable String id, @Valid @RequestBody AssignTicketRequest request) {
        return tickets.assign(id, request);
    }

    /** Opens a maintenance ticket for a bike, with its SLA deadline (SCRUM-76). */
    @PostMapping
    public ResponseEntity<TicketResponse> open(@Valid @RequestBody OpenTicketRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(tickets.open(request));
    }
}
