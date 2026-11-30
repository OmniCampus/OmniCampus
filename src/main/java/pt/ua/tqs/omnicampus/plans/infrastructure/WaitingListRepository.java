package pt.ua.tqs.omnicampus.plans.infrastructure;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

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

    /**
     * How many requests for the same bike type wait ahead of this one: made earlier, or at the same instant with a
     * smaller id, so that every request has its own place (BR-17).
     */
    @Query("select count(w) from WaitingListRequest w where w.bikeType = :bikeType "
        + "and w.status = pt.ua.tqs.omnicampus.plans.domain.WaitingStatus.WAITING "
        + "and (w.requestedAt < :requestedAt or (w.requestedAt = :requestedAt and w.id < :id))")
    long countAhead(@Param("bikeType") BikeType bikeType, @Param("requestedAt") Instant requestedAt,
                    @Param("id") String id);
}
