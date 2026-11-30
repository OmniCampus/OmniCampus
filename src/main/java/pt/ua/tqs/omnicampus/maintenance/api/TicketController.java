package pt.ua.tqs.omnicampus.maintenance.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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

    /** Opens a maintenance ticket for a bike, with its SLA deadline (SCRUM-76). */
    @PostMapping
    public ResponseEntity<TicketResponse> open(@Valid @RequestBody OpenTicketRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(tickets.open(request));
    }
}
