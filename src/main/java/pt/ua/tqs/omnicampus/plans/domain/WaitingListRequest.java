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

    public static final String NO_OPEN_OFFER = "offer is no longer open";
    private static final String NOT_IN_THE_LIST = "request is no longer in the waiting list";
    public static final String OFFER_EXPIRED = "offer has expired";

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

    // The plan bike held for the applicant once the request is OFFERED (SCRUM-55), and the deadline to answer it
    // (SCRUM-56, BR-18); both are cleared when the offer ends.
    @Column(name = "offered_bike_id")
    private String offeredBikeId;

    @Column(name = "offer_expires_at")
    private Instant offerExpiresAt;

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
     * Offers the applicant a plan bike, held for them until {@code expiresAt} (SCRUM-55, BR-18).
     */
    public void offer(String bikeId, Instant expiresAt) {
        if (status != WaitingStatus.WAITING) {
            throw new BusinessRuleViolationException("only a waiting request can receive an offer");
        }
        this.status = WaitingStatus.OFFERED;
        this.offeredBikeId = bikeId;
        this.offerExpiresAt = expiresAt;
    }

    /** An offer accepted in time becomes the holder's plan (BR-14); the request leaves the list. */
    public void accept(Instant now) {
        requireValidOffer(now);
        endOffer(WaitingStatus.ACTIVE);
    }

    /** An offer declined is given up: the applicant leaves the list and the bike goes to the next one (BR-18). */
    public void decline(Instant now) {
        requireValidOffer(now);
        endOffer(WaitingStatus.WITHDRAWN);
    }

    /**
     * The applicant leaves the list, whether still waiting or with an offer open (SCRUM-86). Unlike an answer to the
     * offer it has no deadline: an offer past its 48 hours ends the same way, before the sweep finds it.
     */
    public void withdraw() {
        if (status != WaitingStatus.WAITING && status != WaitingStatus.OFFERED) {
            throw new BusinessRuleViolationException(NOT_IN_THE_LIST);
        }
        end(WaitingStatus.WITHDRAWN);
    }

    /** An offer not answered within its 48 hours ends, and the bike goes to the next applicant (BR-18). */
    public void expire() {
        endOffer(WaitingStatus.EXPIRED);
    }

    // Only an offer still open counts as an answer to it, so a slow reply after the expiry or a second one changes
    // nothing.
    private void requireValidOffer(Instant now) {
        if (status != WaitingStatus.OFFERED) {
            throw new BusinessRuleViolationException(NO_OPEN_OFFER);
        }
        if (!offerExpiresAt.isAfter(now)) {
            throw new BusinessRuleViolationException(OFFER_EXPIRED);
        }
    }

    private void endOffer(WaitingStatus end) {
        if (status != WaitingStatus.OFFERED) {
            throw new BusinessRuleViolationException(NO_OPEN_OFFER);
        }
        end(end);
    }

    private void end(WaitingStatus end) {
        this.status = end;
        this.offeredBikeId = null;
        this.offerExpiresAt = null;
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

    public Instant getOfferExpiresAt() {
        return offerExpiresAt;
    }
}
