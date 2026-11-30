package pt.ua.tqs.omnicampus.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A ride of a bike by an end user, from a terminal (SCRUM-46): an immediate use or a started reservation. */
@Entity
@Table(name = "rides")
public class Ride {

    @Id
    private String id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bike_id", nullable = false)
    private Bike bike;

    // The reservation this ride started, empty for an immediate use.
    @Column(name = "reservation_id")
    private String reservationId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "from_terminal_id", nullable = false)
    private Terminal fromTerminal;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    // When the ride must end: the end of the reserved period, or the maximum duration after an immediate start.
    @Column(name = "due_at", nullable = false)
    private Instant dueAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RideStatus status;

    protected Ride() {
    }

    private Ride(String id, String userId, Bike bike, String reservationId, Terminal fromTerminal, Instant startedAt,
                 Instant dueAt) {
        this.id = id;
        this.userId = userId;
        this.bike = bike;
        this.reservationId = reservationId;
        this.fromTerminal = fromTerminal;
        this.startedAt = startedAt;
        this.dueAt = dueAt;
        this.status = RideStatus.IN_PROGRESS;
    }

    /**
     * A ride in progress from {@code fromTerminal}, the terminal where the bike was docked; the bike must already be
     * in use for it ({@link Bike#startRide} or {@link Bike#startReservedRide}).
     */
    public static Ride start(String id, String userId, Bike bike, Terminal fromTerminal, String reservationId,
                             Instant now, Instant dueAt) {
        if (bike.getState() != BikeState.IN_USE) {
            throw new IllegalStateException("the bike must be in use before the ride starts");
        }
        if (fromTerminal == null) {
            throw new BusinessRuleViolationException(Bike.NOT_AVAILABLE);
        }
        if (!dueAt.isAfter(now)) {
            throw new IllegalArgumentException("a ride must be due after it starts");
        }
        return new Ride(id, userId, bike, reservationId, fromTerminal, now, dueAt);
    }

    public String getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public Bike getBike() {
        return bike;
    }

    public String getReservationId() {
        return reservationId;
    }

    public Terminal getFromTerminal() {
        return fromTerminal;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getDueAt() {
        return dueAt;
    }

    public RideStatus getStatus() {
        return status;
    }
}
