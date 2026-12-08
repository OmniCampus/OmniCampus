package pt.ua.tqs.omnicampus.maintenance.domain;

/** The ticket lifecycle: OPEN, then ASSIGNED to a technician (SCRUM-77), then CLOSED (SCRUM-78). */
public enum TicketStatus {
    OPEN,
    ASSIGNED,
    CLOSED
}
