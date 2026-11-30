package pt.ua.tqs.omnicampus.plans.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import pt.ua.tqs.omnicampus.domain.BikeType;

/** A request for a plan made when no plan bike of its type was free (SCRUM-51); it waits for an offer. */
@Entity
@Table(name = "waiting_list_requests")
public class WaitingListRequest {

    @Id
    private String id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "plan_type", nullable = false)
    private PlanType planType;

    @Enumerated(EnumType.STRING)
    @Column(name = "bike_type", nullable = false)
    private BikeType bikeType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WaitingStatus status;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    protected WaitingListRequest() {
    }

    private WaitingListRequest(String id, String userId, PlanType planType, BikeType bikeType, Instant requestedAt) {
        this.id = id;
        this.userId = userId;
        this.planType = planType;
        this.bikeType = bikeType;
        this.status = WaitingStatus.WAITING;
        this.requestedAt = requestedAt;
    }

    public static WaitingListRequest join(String id, String userId, PlanType planType, BikeType bikeType,
                                          Instant now) {
        return new WaitingListRequest(id, userId, planType, bikeType, now);
    }

    public String getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public PlanType getPlanType() {
        return planType;
    }

    public BikeType getBikeType() {
        return bikeType;
    }

    public WaitingStatus getStatus() {
        return status;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }
}
