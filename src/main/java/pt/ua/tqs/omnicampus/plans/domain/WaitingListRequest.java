package pt.ua.tqs.omnicampus.plans.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.PriorityTier;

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

    // The rank of the applicant's tier when the request was made, 1 to 4 (BR-16); the list is ordered by it, then by
    // the time of request (BR-17).
    @Column(name = "priority_tier", nullable = false)
    private int priorityTier;

    // The plan bike held for the applicant once the request is OFFERED (SCRUM-55).
    @Column(name = "offered_bike_id")
    private String offeredBikeId;

    protected WaitingListRequest() {
    }

    private WaitingListRequest(String id, String userId, PlanType planType, BikeType bikeType, PriorityTier tier,
                               Instant requestedAt) {
        this.id = id;
        this.userId = userId;
        this.planType = planType;
        this.bikeType = bikeType;
        this.status = WaitingStatus.WAITING;
        this.requestedAt = requestedAt;
        this.priorityTier = tier.rank();
    }

    /** A request that waits from {@code now}, with the tier its applicant has at that moment (BR-16, SCRUM-55). */
    public static WaitingListRequest join(String id, String userId, PlanType planType, BikeType bikeType,
                                          PriorityTier tier, Instant now) {
        return new WaitingListRequest(id, userId, planType, bikeType, tier, now);
    }

    /**
     * Offers the applicant a plan bike, held for them (SCRUM-55). Accepting, declining and the 48-hour validity of the
     * offer are SCRUM-56.
     */
    public void offer(String bikeId) {
        if (status != WaitingStatus.WAITING) {
            throw new BusinessRuleViolationException("only a waiting request can receive an offer");
        }
        this.status = WaitingStatus.OFFERED;
        this.offeredBikeId = bikeId;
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

    public PriorityTier getPriorityTier() {
        return PriorityTier.ofRank(priorityTier);
    }

    public String getOfferedBikeId() {
        return offeredBikeId;
    }
}
