package pt.ua.tqs.omnicampus.maintenance.domain;

import java.time.Duration;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A repair of a bike, tracked against the deadline of the SLA agreed with the client (SCRUM-76, BR-29). */
@Entity
@Table(name = "maintenance_tickets")
public class MaintenanceTicket {

    @Id
    private String id;

    @Column(name = "bike_id", nullable = false)
    private String bikeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TicketSeverity severity;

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

    protected MaintenanceTicket() {
    }

    private MaintenanceTicket(String id, String bikeId, TicketSeverity severity, String description, Instant openedAt,
                              Instant deadline) {
        this.id = id;
        this.bikeId = bikeId;
        this.severity = severity;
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
        return new MaintenanceTicket(id, bikeId, severity, description, now, now.plus(sla));
    }

    /**
     * Assigns the ticket to a technician, or to another one (SCRUM-77). The caller checked that the user is a
     * technician (BR-31).
     */
    public void assignTo(String technicianId) {
        if (status != TicketStatus.OPEN && status != TicketStatus.ASSIGNED) {
            throw new IllegalStateException("only an open or assigned ticket can be assigned");
        }
        this.assignedTechnicianId = technicianId;
        this.status = TicketStatus.ASSIGNED;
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
}
