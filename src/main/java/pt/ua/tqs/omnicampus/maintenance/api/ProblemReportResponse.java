package pt.ua.tqs.omnicampus.maintenance.api;

import java.time.Instant;

import pt.ua.tqs.omnicampus.maintenance.domain.MaintenanceTicket;
import pt.ua.tqs.omnicampus.maintenance.domain.ProblemCategory;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketStatus;

/** A problem the caller reported (SCRUM-75), with the severity and the status of the ticket it opened. */
public record ProblemReportResponse(String ticketId, String bikeId, String frameNumber, ProblemCategory category,
                                    String description, TicketSeverity severity, TicketStatus status, Instant reportedAt) {

    public static ProblemReportResponse of(MaintenanceTicket ticket, String frameNumber) {
        return new ProblemReportResponse(ticket.getId(), ticket.getBikeId(), frameNumber, ticket.getCategory(),
            ticket.getDescription(), ticket.getSeverity(), ticket.getStatus(), ticket.getOpenedAt());
    }
}
