package pt.ua.tqs.omnicampus.payments.domain;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;

/** An amount a user owes (Product Specification, Fine); it is UNPAID until paid (SCRUM-61). */
@Entity
@Table(name = "fines")
public class Fine {

    public static final String ALREADY_PAID = "fine is already paid";
    /** BR-20: a late-return fine is taken from the plan deposit, so it is never charged to the card. */
    public static final String LATE_RETURN_FROM_DEPOSIT = "late-return fines are taken from the plan deposit";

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

    @Column(name = "plan_id")
    private String planId;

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
                 String planId, String reservationId, Instant createdAt) {
        this.id = id;
        this.userId = userId;
        this.type = type;
        this.amount = amount;
        this.reason = reason;
        this.rideId = rideId;
        this.planId = planId;
        this.reservationId = reservationId;
        this.status = FineStatus.UNPAID;
        this.createdAt = createdAt;
    }

    /** The overtime fine of a ride (BR-19); its amount must be positive. */
    public static Fine overtime(String id, String userId, String rideId, int overtimeMinutes, BigDecimal amount,
                                Instant now) {
        return new Fine(id, userId, FineType.OVERTIME, positive(amount), "overtime of " + overtimeMinutes + " minutes",
            rideId, null, null, now);
    }

    /** The fine for a repeated no-show (BR-21), naming the missed reservation; its amount must be positive. */
    public static Fine noShow(String id, String userId, String reservationId, long noShowsInWindow, BigDecimal amount,
                              Instant now) {
        return new Fine(id, userId, FineType.NO_SHOW, positive(amount), noShowsInWindow + " no-shows in the window",
            null, null, reservationId, now);
    }

    /** The daily fine of a plan bike still out after the end of its plan (BR-20); its amount must be positive. */
    public static Fine lateReturn(String id, String userId, String planId, long daysLate, BigDecimal amount,
                                  Instant now) {
        return new Fine(id, userId, FineType.LATE_RETURN, positive(amount), reasonOf(daysLate), null, planId, null,
            now);
    }

    /**
     * A damage found at the inspection of a returned bike, from the client's price list (SCRUM-60, BR-22), linked to
     * the ride or plan of the user who had the bike last. The part taken from the plan's deposit is paid at once; the
     * rest is charged to the user and blocks them until it is paid (BR-23).
     */
    public static Fine damage(String id, String userId, String rideId, String planId, String item, BigDecimal amount,
                              boolean fromDeposit, Instant now) {
        Fine fine = new Fine(id, userId, FineType.DAMAGE, positive(amount),
            "damage: " + item + (fromDeposit ? ", taken from the deposit" : ""), rideId, planId, null, now);
        if (fromDeposit) {
            fine.status = FineStatus.PAID;
        }
        return fine;
    }

    /** The daily job keeps the late-return fine of a plan up to date as the days go by (BR-20). */
    public void repriceLateReturn(long daysLate, BigDecimal amount) {
        this.amount = positive(amount);
        this.reason = reasonOf(daysLate);
    }

    private static String reasonOf(long daysLate) {
        return "late return of " + daysLate + " days";
    }

    private static BigDecimal positive(BigDecimal amount) {
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("a fine must have a positive amount");
        }
        return amount;
    }

    /**
     * Whether the user can pay this fine with their card (SCRUM-61): it is unpaid and not a late return, which is
     * taken from the plan deposit when the plan closes (BR-20).
     */
    public boolean isPayableByCard() {
        return status == FineStatus.UNPAID && type != FineType.LATE_RETURN;
    }

    /** The same rule for the payment endpoint, which says why a fine cannot be paid with the card (SCRUM-61). */
    public void requirePayableByCard() {
        if (status == FineStatus.PAID) {
            throw new BusinessRuleViolationException(ALREADY_PAID);
        }
        if (!isPayableByCard()) {
            throw new BusinessRuleViolationException(LATE_RETURN_FROM_DEPOSIT);
        }
    }

    /** The fine was paid through the payment gateway (SCRUM-61). */
    public void markPaid() {
        if (status == FineStatus.PAID) {
            throw new BusinessRuleViolationException(ALREADY_PAID);
        }
        status = FineStatus.PAID;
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

    public String getPlanId() {
        return planId;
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
