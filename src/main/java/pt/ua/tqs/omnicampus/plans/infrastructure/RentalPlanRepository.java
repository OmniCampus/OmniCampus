package pt.ua.tqs.omnicampus.plans.infrastructure;

import java.time.Instant;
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

    boolean existsByUserIdAndStatusIn(String userId, Collection<PlanStatus> statuses);

    /** Whether the user has a plan of this bike in one of these statuses (SCRUM-75). */
    boolean existsByUserIdAndBikeIdAndStatusIn(String userId, String bikeId, Collection<PlanStatus> statuses);

    Optional<RentalPlan> findByUserIdAndBikeIdAndStatus(String userId, String bikeId, PlanStatus status);

    /** The plans whose payment deadline passed: the sweep expires them and frees their bikes (BR-14). */
    List<RentalPlan> findByStatusAndPaymentExpiresAtBefore(PlanStatus status, Instant now);

    List<RentalPlan> findByUserIdOrderByCreatedAtDesc(String userId);

    /** The plans still out after their last day, for the operator: none has been returned yet (BR-20). */
    @Query("select p from RentalPlan p where p.status in :statuses and p.endDate < :today order by p.endDate, p.id")
    List<RentalPlan> findDueForReturn(@Param("statuses") Collection<PlanStatus> statuses,
                                      @Param("today") LocalDate today);

    /**
     * The same plan for the daily late-return job, its row locked until the job's transaction ends: a return of the
     * same plan at the same time waits for it, and neither writes over the other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from RentalPlan p where p.id = :id")
    Optional<RentalPlan> lockById(@Param("id") String id);

    /**
     * The latest closed plan of the bike whose return still waits for the inspection, or whose deposit still waits for
     * its refund after it (SCRUM-60), locked until the transaction ends so it is inspected once.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select p from RentalPlan p where p.bikeId = :bikeId and p.status = pt.ua.tqs.omnicampus.plans.domain.PlanStatus.CLOSED
            and (p.inspectedAt is null or p.depositStatus = pt.ua.tqs.omnicampus.plans.domain.DepositStatus.HELD)
        order by p.createdAt desc limit 1""")
    Optional<RentalPlan> findReturnToInspect(@Param("bikeId") String bikeId);

    /** The plan, locked until the transaction ends, so it is paid or closed once (SCRUM-52, BR-14). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from RentalPlan p where p.id = :id")
    Optional<RentalPlan> findByIdForUpdate(@Param("id") String id);
}
