package pt.ua.tqs.omnicampus.payments.domain;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** An amount a user owes (Product Specification, Fine); it is UNPAID until paid (SCRUM-61). */
@Entity
@Table(name = "fines")
public class Fine {

    @Id
    private String id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FineType type;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false)
    private String reason;

    @Column(name = "ride_id")
    private String rideId;

    @Column(name = "reservation_id")
    private String reservationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FineStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Fine() {
    }

    private Fine(String id, String userId, FineType type, BigDecimal amount, String reason, String rideId,
                 String reservationId, Instant createdAt) {
        this.id = id;
        this.userId = userId;
        this.type = type;
        this.amount = amount;
        this.reason = reason;
        this.rideId = rideId;
        this.reservationId = reservationId;
        this.status = FineStatus.UNPAID;
        this.createdAt = createdAt;
    }

    /** The overtime fine of a ride (BR-19); its amount must be positive. */
    public static Fine overtime(String id, String userId, String rideId, int overtimeMinutes, BigDecimal amount,
                                Instant now) {
        requirePositive(amount);
        return new Fine(id, userId, FineType.OVERTIME, amount, "overtime of " + overtimeMinutes + " minutes", rideId,
            null, now);
    }

    /** The fine for a repeated no-show (BR-21), naming the missed reservation; its amount must be positive. */
    public static Fine noShow(String id, String userId, String reservationId, long noShowsInWindow, BigDecimal amount,
                              Instant now) {
        requirePositive(amount);
        return new Fine(id, userId, FineType.NO_SHOW, amount, noShowsInWindow + " no-shows in the window", null,
            reservationId, now);
    }

    private static void requirePositive(BigDecimal amount) {
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("a fine must have a positive amount");
        }
    }

    public String getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public FineType getType() {
        return type;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getReason() {
        return reason;
    }

    public String getRideId() {
        return rideId;
    }

    public String getReservationId() {
        return reservationId;
    }

    public FineStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
