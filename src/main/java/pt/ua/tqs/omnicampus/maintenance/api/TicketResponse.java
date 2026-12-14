package pt.ua.tqs.omnicampus.maintenance.api;

import java.time.Duration;
import java.time.Instant;

import pt.ua.tqs.omnicampus.maintenance.domain.MaintenanceTicket;
import pt.ua.tqs.omnicampus.maintenance.domain.SlaFlag;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketStatus;

/**
 * A maintenance ticket with its SLA deadline, the technician it is assigned to, if any, and, once closed, its
 * resolution and time to repair (SCRUM-78), and where it stands against its deadline (SCRUM-79).
 */
public record TicketResponse(String id, String bikeId, String frameNumber, TicketSeverity severity, String faultCode,
                             String description, TicketStatus status, Instant openedAt, Instant deadline, String assignedTechnicianId,
                             String resolution, Instant closedAt, Long timeToRepairMinutes, SlaFlag sla) {

    public static TicketResponse of(MaintenanceTicket ticket, String frameNumber, SlaFlag sla) {
        Duration timeToRepair = ticket.timeToRepair();
        return new TicketResponse(ticket.getId(), ticket.getBikeId(), frameNumber, ticket.getSeverity(),
            ticket.getFaultCode(), ticket.getDescription(), ticket.getStatus(), ticket.getOpenedAt(), ticket.getDeadline(),
            ticket.getAssignedTechnicianId(), ticket.getResolution(), ticket.getClosedAt(),
            timeToRepair == null ? null : timeToRepair.toMinutes(), sla);
    }
}
