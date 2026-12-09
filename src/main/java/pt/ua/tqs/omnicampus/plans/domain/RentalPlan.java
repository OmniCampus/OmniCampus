package pt.ua.tqs.omnicampus.plans.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;

/** A bike held for one user for a month, a semester or a year (SCRUM-51, BR-11, BR-13), paid before it is active (BR-14). */
@Entity
@Table(name = "rental_plans")
public class RentalPlan {

    /** BR-14: only an unpaid plan can be activated, so a plan is paid once. */
    public static final String NOT_PENDING_PAYMENT = "plan is not awaiting payment";
    /** Only a plan that started can be closed. */
    public static final String NOT_ACTIVE = "plan is not active";
    /** A deposit that is not held cannot be returned. */
    public static final String DEPOSIT_NOT_HELD = "deposit is not held";
    /** BR-15: a plan is renewed only in its last 7 days. */
    public static final String NOT_IN_RENEWAL_WINDOW = "plan can be renewed only in its last 7 days";
    /** BR-15: how many days before its end, counting its last day, a plan can be renewed. */
    public static final int RENEWAL_WINDOW_DAYS = 7;
    /** Only a plan awaiting payment can expire (BR-14). */
    public static final String NOT_PENDING_EXPIRY = "plan is not awaiting payment";

    @Id
    private String id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "bike_id", nullable = false)
    private String bikeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "plan_type", nullable = false)
    private PlanType planType;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    // The last day of the plan, included.
    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Column(name = "deposit_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal depositAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "deposit_status")
    private DepositStatus depositStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PlanStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** BR-14: the payment deadline, after which an unpaid plan expires and frees its bike. */
    @Column(name = "payment_expires_at")
    private Instant paymentExpiresAt;

    protected RentalPlan() {
    }

    private RentalPlan(String id, String userId, String bikeId, PlanType planType, LocalDate startDate,
                       LocalDate endDate, BigDecimal price, BigDecimal depositAmount, Instant paymentExpiresAt,
                       Instant createdAt) {
        this.id = id;
        this.userId = userId;
        this.bikeId = bikeId;
        this.planType = planType;
        this.startDate = startDate;
        this.endDate = endDate;
        this.price = price;
        this.depositAmount = depositAmount;
        this.paymentExpiresAt = paymentExpiresAt;
        this.status = PlanStatus.PENDING_PAYMENT;
        this.createdAt = createdAt;
    }

    /**
     * A requested plan of this type from {@code startDate}, with the bike held for it; its end comes from the calendar
     * (BR-11). It waits for payment before it is ACTIVE (BR-14).
     */
    public static RentalPlan subscribe(String id, String userId, String bikeId, PlanType type, LocalDate startDate,
                                       AcademicCalendar calendar, BigDecimal price, BigDecimal deposit,
                                       Duration paymentValidity, Instant now) {
        return new RentalPlan(id, userId, bikeId, type, startDate, calendar.endOf(type, startDate), price, deposit,
            now.plus(paymentValidity), now);
    }

    /** BR-14: the price and the deposit were paid in one authorisation, so the plan is ACTIVE and its deposit HELD. */
    public void activate() {
        if (status != PlanStatus.PENDING_PAYMENT) {
            throw new BusinessRuleViolationException(NOT_PENDING_PAYMENT);
        }
        status = PlanStatus.ACTIVE;
        if (depositAmount.signum() > 0) {
            depositStatus = DepositStatus.HELD;
        }
    }

    /** BR-14: the payment deadline has passed, so the plan can no longer be paid and its bike is freed. */
    public boolean paymentOverdue(Instant now) {
        return status == PlanStatus.PENDING_PAYMENT && paymentExpiresAt != null && !now.isBefore(paymentExpiresAt);
    }

    /** BR-14: the plan was never paid before its deadline: it expires and stops holding the bike and the user's place. */
    public void expire() {
        if (status != PlanStatus.PENDING_PAYMENT) {
            throw new BusinessRuleViolationException(NOT_PENDING_EXPIRY);
        }
        status = PlanStatus.EXPIRED;
    }

    /** True from the first campus day after the last day of the plan (BR-14). */
    public boolean hasEnded(LocalDate today) {
        return endDate.isBefore(today);
    }

    /** BR-15: from 6 days before the last day of the plan to that last day, so 7 days with the last one. */
    public boolean inRenewalWindow(LocalDate today) {
        return !today.isAfter(endDate) && today.isAfter(endDate.minusDays(RENEWAL_WINDOW_DAYS));
    }

    /** BR-15: only an active plan in its last 7 days can be renewed. */
    public void requireRenewable(LocalDate today) {
        if (status != PlanStatus.ACTIVE) {
            throw new BusinessRuleViolationException(NOT_ACTIVE);
        }
        if (!inRenewalWindow(today)) {
            throw new BusinessRuleViolationException(NOT_IN_RENEWAL_WINDOW);
        }
    }

    /**
     * BR-15: the renewal was paid, so the plan continues to its new last day at the price of the new period; the bike
     * and the deposit stay held.
     */
    public void renew(LocalDate newEndDate, BigDecimal newPrice) {
        if (status != PlanStatus.ACTIVE) {
            throw new BusinessRuleViolationException(NOT_ACTIVE);
        }
        if (!newEndDate.isAfter(endDate)) {
            throw new IllegalArgumentException("a renewal moves the end of the plan later");
        }
        endDate = newEndDate;
        price = newPrice;
    }

    /**
     * The plan ended with its bike returned, at its end or early (SCRUM-53): it is closed, and its deposit is returned
     * if one is held (BR-14, BR-15).
     */
    public void close() {
        if (status != PlanStatus.ACTIVE) {
            throw new BusinessRuleViolationException(NOT_ACTIVE);
        }
        status = PlanStatus.CLOSED;
    }

    /** BR-20: the deposit is fully taken by the fines of the plan, so nothing goes back. */
    public void forfeitDeposit() {
        if (depositStatus != DepositStatus.HELD) {
            throw new BusinessRuleViolationException(DEPOSIT_NOT_HELD);
        }
        depositStatus = DepositStatus.FORFEITED;
    }

    /** The deposit went back to the user through the payment gateway (BR-14, BR-25). */
    public void refundDeposit() {
        if (depositStatus != DepositStatus.HELD) {
            throw new BusinessRuleViolationException(DEPOSIT_NOT_HELD);
        }
        depositStatus = DepositStatus.REFUNDED;
    }

    /** The amount authorised in one charge when the plan starts: its price and its refundable deposit (BR-14). */
    public BigDecimal total() {
        return price.add(depositAmount).setScale(2, RoundingMode.HALF_UP);
    }

    public String getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public String getBikeId() {
        return bikeId;
    }

    public PlanType getPlanType() {
        return planType;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    /** The instant the plan's bike is due back: the start of the day after its last day, in the campus time zone. */
    public Instant dueAt(ZoneId zone) {
        return endDate.plusDays(1).atStartOfDay(zone).toInstant();
    }

    /** BR-20: the bike was not back 30 days after the end of the plan. */
    public void flagNotReturned() {
        this.status = PlanStatus.NOT_RETURNED;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public BigDecimal getDepositAmount() {
        return depositAmount;
    }

    public DepositStatus getDepositStatus() {
        return depositStatus;
    }

    public PlanStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getPaymentExpiresAt() {
        return paymentExpiresAt;
    }
}
