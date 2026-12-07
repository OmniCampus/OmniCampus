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

/** A short reservation of a bike by an end user for a period (SCRUM-45), cancelled or expired by SCRUM-48. */
@Entity
@Table(name = "reservations")
public class Reservation {

    public static final String NOT_STARTED_YET = "reservation has not started yet";
    public static final String PERIOD_OVER = "reservation period is over";
    public static final String TOO_LATE_TO_CANCEL = "reservation can only be cancelled before its start time";
    public static final String RIDE_IN_PROGRESS = "a ride in progress cannot be cancelled";
    public static final String NOT_ACTIVE = "reservation is no longer active";
    public static final String CHANGED_MEANWHILE = "the reservation changed meanwhile, try again";

    @Id
    private String id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bike_id", nullable = false)
    private Bike bike;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false)
    private Instant endAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReservationStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Reservation() {
    }

    private Reservation(String id, String userId, Bike bike, ReservationPeriod period, Instant createdAt) {
        this.id = id;
        this.userId = userId;
        this.bike = bike;
        this.startAt = period.start();
        this.endAt = period.end();
        this.status = ReservationStatus.CONFIRMED;
        this.createdAt = createdAt;
    }

    /** A confirmed reservation; the bike must already have been reserved for it ({@link Bike#reserve}). */
    public static Reservation confirm(String id, String userId, Bike bike, ReservationPeriod period, Instant now) {
        if (bike.getState() != BikeState.RESERVED) {
            throw new IllegalStateException("the bike must be reserved before the reservation is confirmed");
        }
        return new Reservation(id, userId, bike, period, now);
    }

    /**
     * Starts the ride of this reservation at {@code now} (SCRUM-46): from the start of the reserved period until its
     * end. The ride must end by the end of the period.
     */
    public void start(Instant now) {
        if (status != ReservationStatus.CONFIRMED) {
            throw new IllegalStateException("only a confirmed reservation can start");
        }
        if (now.isBefore(startAt)) {
            throw new BusinessRuleViolationException(NOT_STARTED_YET);
        }
        if (!now.isBefore(endAt)) {
            throw new BusinessRuleViolationException(PERIOD_OVER);
        }
        status = ReservationStatus.STARTED;
    }

    /**
     * Cancels the reservation at {@code now} and releases its bike (BR-09): only before its start time, and never
     * once its ride started, which is ended at a terminal instead.
     */
    public void cancel(Instant now) {
        if (status == ReservationStatus.STARTED) {
            throw new BusinessRuleViolationException(RIDE_IN_PROGRESS);
        }
        if (status != ReservationStatus.CONFIRMED) {
            throw new BusinessRuleViolationException(NOT_ACTIVE);
        }
        if (!now.isBefore(startAt)) {
            throw new BusinessRuleViolationException(TOO_LATE_TO_CANCEL);
        }
        status = ReservationStatus.CANCELLED;
        bike.release();
    }

    /** Whether this confirmed reservation was not started within {@code noShowAfter} of its start time (BR-09). */
    public boolean isOverdue(Instant now, Duration noShowAfter) {
        return status == ReservationStatus.CONFIRMED && !now.isBefore(startAt.plus(noShowAfter));
    }

    /** Expires an overdue reservation as NO_SHOW and releases its bike (BR-09); it counts for BR-21 (SCRUM-59). */
    public void expire(Instant now, Duration noShowAfter) {
        if (!isOverdue(now, noShowAfter)) {
            throw new IllegalStateException("only an overdue confirmed reservation expires");
        }
        status = ReservationStatus.NO_SHOW;
        bike.release();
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

    public Instant getStartAt() {
        return startAt;
    }

    public Instant getEndAt() {
        return endAt;
    }

    public ReservationStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
