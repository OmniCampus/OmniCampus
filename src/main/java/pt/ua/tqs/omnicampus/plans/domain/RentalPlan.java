package pt.ua.tqs.omnicampus.plans.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A bike held for one user for a month, a semester or a year (SCRUM-51, BR-11, BR-13). */
@Entity
@Table(name = "rental_plans")
public class RentalPlan {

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

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PlanStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected RentalPlan() {
    }

    private RentalPlan(String id, String userId, String bikeId, PlanType planType, LocalDate startDate,
                       LocalDate endDate, BigDecimal price, Instant createdAt) {
        this.id = id;
        this.userId = userId;
        this.bikeId = bikeId;
        this.planType = planType;
        this.startDate = startDate;
        this.endDate = endDate;
        this.price = price;
        this.status = PlanStatus.ACTIVE;
        this.createdAt = createdAt;
    }

    /**
     * An active plan of this type from {@code startDate}, with the bike held for it; its end comes from the calendar
     * (BR-11). Paying it is SCRUM-52.
     */
    public static RentalPlan subscribe(String id, String userId, String bikeId, PlanType type, LocalDate startDate,
                                       AcademicCalendar calendar, BigDecimal price, Instant now) {
        return new RentalPlan(id, userId, bikeId, type, startDate, calendar.endOf(type, startDate), price, now);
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

    public PlanStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
