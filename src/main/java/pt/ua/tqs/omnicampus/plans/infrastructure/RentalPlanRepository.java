package pt.ua.tqs.omnicampus.plans.infrastructure;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;

import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;

@Repository
public interface RentalPlanRepository extends JpaRepository<RentalPlan, String> {

    boolean existsByUserIdAndStatusIn(String userId, Collection<PlanStatus> statuses);

    Optional<RentalPlan> findByUserIdAndBikeIdAndStatus(String userId, String bikeId, PlanStatus status);

    /** The plans whose payment deadline passed: the sweep expires them and frees their bikes (BR-14). */
    List<RentalPlan> findByStatusAndPaymentExpiresAtBefore(PlanStatus status, Instant now);

    List<RentalPlan> findByUserIdOrderByCreatedAtDesc(String userId);

    /** The plan, locked until the transaction ends, so it is paid or closed once (SCRUM-52, BR-14). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from RentalPlan p where p.id = :id")
    Optional<RentalPlan> findByIdForUpdate(@Param("id") String id);
}
