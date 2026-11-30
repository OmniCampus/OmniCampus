package pt.ua.tqs.omnicampus.domain;

import java.time.Duration;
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

    public static final String ALREADY_ENDED = "ride already ended";
    private static final long SECONDS_PER_MINUTE = 60;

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

    // The plan whose holder rides its bike (SCRUM-51), empty for a short ride.
    @Column(name = "plan_id")
    private String planId;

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

    @Column(name = "ended_at")
    private Instant endedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "to_terminal_id")
    private Terminal toTerminal;

    // Started minutes after dueAt, 0 for a ride ended in time (BR-19).
    @Column(name = "overtime_minutes")
    private Integer overtimeMinutes;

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
        return create(id, userId, bike, fromTerminal, reservationId, now, dueAt);
    }

    /** A ride of a plan holder on their bike (SCRUM-51, BR-13), due when the plan ends. */
    public static Ride startPlanRide(String id, String userId, Bike bike, Terminal fromTerminal, String planId,
                                     Instant now, Instant planEndsAt) {
        Ride ride = create(id, userId, bike, fromTerminal, null, now, planEndsAt);
        ride.planId = planId;
        return ride;
    }

    private static Ride create(String id, String userId, Bike bike, Terminal fromTerminal, String reservationId,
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

    /**
     * Ends the ride at the terminal where its bike was docked (SCRUM-47). Overtime counts every started minute after
     * {@code dueAt}, so a bike returned 10 seconds late has 1 minute of overtime.
     */
    public void end(Terminal at, Instant now) {
        if (status != RideStatus.IN_PROGRESS) {
            throw new BusinessRuleViolationException(ALREADY_ENDED);
        }
        // Overtime is fined on short rides only (BR-19); a plan bike returned late is SCRUM-58 (BR-20).
        long lateSeconds = planId != null ? 0 : Math.max(0, Duration.between(dueAt, now).getSeconds());
        this.overtimeMinutes = (int) ((lateSeconds + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE);
        this.endedAt = now;
        this.toTerminal = at;
        this.status = RideStatus.ENDED;
    }

    /** Whole minutes from start to end, or null while the ride is in progress. */
    public Long getDurationMinutes() {
        return endedAt == null ? null : Duration.between(startedAt, endedAt).toMinutes();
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

    public String getPlanId() {
        return planId;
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

    public Instant getEndedAt() {
        return endedAt;
    }

    public Terminal getToTerminal() {
        return toTerminal;
    }

    public Integer getOvertimeMinutes() {
        return overtimeMinutes;
    }
}
