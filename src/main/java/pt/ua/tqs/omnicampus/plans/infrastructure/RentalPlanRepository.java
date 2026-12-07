package pt.ua.tqs.omnicampus.plans.infrastructure;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;

@Repository
public interface RentalPlanRepository extends JpaRepository<RentalPlan, String> {

    boolean existsByUserIdAndStatus(String userId, PlanStatus status);

    Optional<RentalPlan> findByUserIdAndBikeIdAndStatus(String userId, String bikeId, PlanStatus status);

    List<RentalPlan> findByUserIdOrderByCreatedAtDesc(String userId);

    /** The plans still out after their last day, for the operator: none has been returned yet (BR-20). */
    @Query("select p from RentalPlan p where p.status in :statuses and p.endDate < :today order by p.endDate, p.id")
    List<RentalPlan> findDueForReturn(@Param("statuses") Collection<PlanStatus> statuses,
                                      @Param("today") LocalDate today);

    /**
     * The same plans for the daily late-return job, each row locked until the job's transaction ends: a return of the
     * same plan at the same time waits for it, and neither writes over the other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from RentalPlan p where p.status in :statuses and p.endDate < :today order by p.id")
    List<RentalPlan> lockDueForReturn(@Param("statuses") Collection<PlanStatus> statuses,
                                      @Param("today") LocalDate today);
}
