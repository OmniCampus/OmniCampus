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

/** A short reservation of a bike by an end user for a period (SCRUM-45). */
@Entity
@Table(name = "reservations")
public class Reservation {

    public static final String NOT_STARTED_YET = "reservation has not started yet";
    public static final String PERIOD_OVER = "reservation period is over";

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
