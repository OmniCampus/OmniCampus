package pt.ua.tqs.omnicampus.plans.infrastructure;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.plans.domain.WaitingListRequest;
import pt.ua.tqs.omnicampus.plans.domain.WaitingStatus;

@Repository
public interface WaitingListRepository extends JpaRepository<WaitingListRequest, String> {

    boolean existsByUserIdAndStatusIn(String userId, Collection<WaitingStatus> statuses);

    List<WaitingListRequest> findByUserIdOrderByRequestedAtDesc(String userId);

    boolean existsByBikeTypeAndStatus(BikeType bikeType, WaitingStatus status);

    /** Whether a request in this status waits for the type with a higher priority, a lower rank, than {@code tier}. */
    boolean existsByBikeTypeAndStatusAndPriorityTierLessThan(BikeType bikeType, WaitingStatus status, int tier);

    /**
     * How many requests for the same bike type wait ahead of this one (BR-17): a lower tier first, then within the
     * tier those made earlier, or at the same instant with a smaller id, so that every request has its own place. The
     * length of the plan asked for does not count.
     */
    @Query("select count(w) from WaitingListRequest w where w.bikeType = :bikeType "
        + "and w.status = pt.ua.tqs.omnicampus.plans.domain.WaitingStatus.WAITING "
        + "and (w.priorityTier < :tier or (w.priorityTier = :tier and (w.requestedAt < :requestedAt "
        + "or (w.requestedAt = :requestedAt and w.id < :id))))")
    long countAhead(@Param("bikeType") BikeType bikeType, @Param("tier") int tier,
                    @Param("requestedAt") Instant requestedAt, @Param("id") String id);

    /**
     * The first request waiting for this bike type, in the order of {@link #countAhead}, locked until the transaction
     * ends; a request locked by a concurrent offer is skipped, so two freed bikes never go to the same request.
     */
    @Query(value = "SELECT * FROM waiting_list_requests WHERE bike_type = :bikeType AND status = 'WAITING'"
        + " ORDER BY priority_tier, requested_at, id LIMIT 1 FOR UPDATE SKIP LOCKED", nativeQuery = true)
    Optional<WaitingListRequest> findNextForUpdate(@Param("bikeType") String bikeType);

    /** The request this offer belongs to, locked until the transaction ends, so an answer and the sweep cannot race. */
    @Query(value = "SELECT * FROM waiting_list_requests WHERE id = :id FOR UPDATE", nativeQuery = true)
    Optional<WaitingListRequest> findByIdForUpdate(@Param("id") String id);

    /**
     * The offers of this bike type whose validity is over at {@code now} (BR-18), locked until the transaction ends; an
     * offer another run is already handling is skipped.
     */
    @Query(value = "SELECT * FROM waiting_list_requests WHERE bike_type = :bikeType AND status = 'OFFERED'"
        + " AND offer_expires_at <= :now ORDER BY offer_expires_at, id FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<WaitingListRequest> findExpiredOffersForUpdate(@Param("bikeType") String bikeType,
                                                        @Param("now") Instant now);
}
