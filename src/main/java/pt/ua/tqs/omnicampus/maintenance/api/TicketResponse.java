package pt.ua.tqs.omnicampus.maintenance.api;

import java.time.Instant;

import pt.ua.tqs.omnicampus.maintenance.domain.MaintenanceTicket;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketStatus;

/** A maintenance ticket with its SLA deadline and the technician it is assigned to, if any. */
public record TicketResponse(String id, String bikeId, TicketSeverity severity, String description, TicketStatus status,
                             Instant openedAt, Instant deadline, String assignedTechnicianId) {

    public static TicketResponse of(MaintenanceTicket ticket) {
        return new TicketResponse(ticket.getId(), ticket.getBikeId(), ticket.getSeverity(), ticket.getDescription(),
            ticket.getStatus(), ticket.getOpenedAt(), ticket.getDeadline(), ticket.getAssignedTechnicianId());
    }
}
