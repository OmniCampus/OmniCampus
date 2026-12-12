package pt.ua.tqs.omnicampus.maintenance.domain;

import java.time.Duration;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.TicketAccessDeniedException;

/** A repair of a bike, tracked against the deadline of the SLA agreed with the client (SCRUM-76, BR-29). */
@Entity
@Table(name = "maintenance_tickets")
public class MaintenanceTicket {

    public static final String NOT_THE_ASSIGNEE = "only the assigned technician can close the ticket";
    public static final String ALREADY_CLOSED = "ticket is already closed";

    @Id
    private String id;

    @Column(name = "bike_id", nullable = false)
    private String bikeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TicketSeverity severity;

    // The code of the fault that opened the ticket (SCRUM-82); empty for a ticket the operator opened.
    @Column(name = "fault_code")
    private String faultCode;

    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TicketStatus status;

    @Column(name = "opened_at", nullable = false)
    private Instant openedAt;

    @Column(nullable = false)
    private Instant deadline;

    // The technician responsible for the repair (SCRUM-77); only technicians are assigned (BR-31).
    @Column(name = "assigned_technician_id")
    private String assignedTechnicianId;

    // What the technician did, and when the ticket was closed (SCRUM-78).
    private String resolution;

    @Column(name = "closed_at")
    private Instant closedAt;

    // Who reported the problem and its category (SCRUM-75); empty for a ticket of the operator or of a fault.
    @Column(name = "reporter_id")
    private String reporterId;

    @Enumerated(EnumType.STRING)
    private ProblemCategory category;

    // Whether the ticket keeps the bike out of service (BR-26): all do, except a report that is not about safety.
    @Column(name = "holds_bike", nullable = false)
    private boolean holdsBike = true;

    protected MaintenanceTicket() {
    }

    private MaintenanceTicket(String id, String bikeId, TicketSeverity severity, String faultCode, String description,
                              Instant openedAt, Instant deadline) {
        this.id = id;
        this.bikeId = bikeId;
        this.severity = severity;
        this.faultCode = faultCode;
        this.description = description;
        this.status = TicketStatus.OPEN;
        this.openedAt = openedAt;
        this.deadline = deadline;
    }

    /** An open ticket, due {@code sla} after it is opened (BR-29). */
    public static MaintenanceTicket open(String id, String bikeId, TicketSeverity severity, String description,
                                         Instant now, Duration sla) {
        if (sla.isNegative() || sla.isZero()) {
            throw new IllegalArgumentException("an SLA must be positive");
        }
        return new MaintenanceTicket(id, bikeId, severity, null, description, now, now.plus(sla));
    }

    /**
     * An open ticket for a fault the fleet reported (SCRUM-82, BR-29): the code of the fault is kept, from which the
     * severity and the deadline follow as for any other ticket.
     */
    public static MaintenanceTicket forFault(String id, String bikeId, TicketSeverity severity, String faultCode,
                                             Instant now, Duration sla) {
        if (faultCode == null || faultCode.isBlank()) {
            throw new IllegalArgumentException("a fault ticket needs its code");
        }
        MaintenanceTicket ticket = open(id, bikeId, severity, null, now, sla);
        ticket.faultCode = faultCode;
        return ticket;
    }

    /**
     * An open ticket for a problem an end user reported (SCRUM-75, BR-29). Only a safety report holds the bike out of
     * service; the others leave it in service while the operator triages them.
     */
    public static MaintenanceTicket reported(String id, String bikeId, String reporterId, ProblemCategory category,
                                             String description, TicketSeverity severity, Instant now, Duration sla,
                                             boolean holdsBike) {
        MaintenanceTicket ticket = open(id, bikeId, severity, description, now, sla);
        ticket.reporterId = reporterId;
        ticket.category = category;
        ticket.holdsBike = holdsBike;
        return ticket;
    }

    /**
     * Assigns the ticket to a technician, or to another one (SCRUM-77). The caller checked that the user is a
     * technician (BR-31).
     */
    public void assignTo(String technicianId) {
        // A closed ticket stays with the technician who closed it (SCRUM-78).
        if (status == TicketStatus.CLOSED) {
            throw new BusinessRuleViolationException(ALREADY_CLOSED);
        }
        this.assignedTechnicianId = technicianId;
        this.status = TicketStatus.ASSIGNED;
    }

    /**
     * Closes the ticket with what was done (SCRUM-78): only the technician it is assigned to may close it (BR-31). The
     * time to repair runs from opening to closing.
     */
    public void close(String technicianId, String resolution, Instant now) {
        if (status == TicketStatus.CLOSED) {
            throw new BusinessRuleViolationException(ALREADY_CLOSED);
        }
        if (status != TicketStatus.ASSIGNED || !assignedTechnicianId.equals(technicianId)) {
            throw new TicketAccessDeniedException(NOT_THE_ASSIGNEE);
        }
        this.resolution = resolution;
        this.closedAt = now;
        this.status = TicketStatus.CLOSED;
    }

    /**
     * Where the ticket stands against its deadline at {@code now} (SCRUM-79, BR-30): BREACHED past it, and AT_RISK when
     * less than {@code atRiskPercent} % of its SLA time is left, the deadline itself included. A closed ticket is judged
     * at its closing, with the same rule, so its flag no longer changes: one closed late stays BREACHED, and one closed
     * with too little time left stays AT_RISK.
     */
    public SlaFlag slaFlag(Instant now, int atRiskPercent) {
        Instant at = closedAt == null ? now : closedAt;
        if (at.isAfter(deadline)) {
            return SlaFlag.BREACHED;
        }
        long left = Duration.between(at, deadline).toSeconds();
        long sla = Duration.between(openedAt, deadline).toSeconds();
        return left * 100 < sla * atRiskPercent ? SlaFlag.AT_RISK : SlaFlag.ON_TRACK;
    }

    /** From opening to closing, or null while the ticket is not closed. */
    public Duration timeToRepair() {
        return closedAt == null ? null : Duration.between(openedAt, closedAt);
    }

    public String getId() {
        return id;
    }

    public String getBikeId() {
        return bikeId;
    }

    public TicketSeverity getSeverity() {
        return severity;
    }

    public String getFaultCode() {
        return faultCode;
    }

    public String getDescription() {
        return description;
    }

    public TicketStatus getStatus() {
        return status;
    }

    public Instant getOpenedAt() {
        return openedAt;
    }

    public Instant getDeadline() {
        return deadline;
    }

    public String getAssignedTechnicianId() {
        return assignedTechnicianId;
    }

    public String getResolution() {
        return resolution;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public String getReporterId() {
        return reporterId;
    }

    public ProblemCategory getCategory() {
        return category;
    }

    public boolean holdsBike() {
        return holdsBike;
    }
}
