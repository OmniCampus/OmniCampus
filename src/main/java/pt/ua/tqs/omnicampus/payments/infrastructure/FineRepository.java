package pt.ua.tqs.omnicampus.payments.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;

import pt.ua.tqs.omnicampus.payments.domain.ContestStatus;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.FineStatus;
import pt.ua.tqs.omnicampus.payments.domain.FineType;
import pt.ua.tqs.omnicampus.payments.domain.PaymentStatus;

@Repository
public interface FineRepository extends JpaRepository<Fine, String> {

    List<Fine> findByUserIdOrderByCreatedAtDesc(String userId);

    Optional<Fine> findByPlanIdAndType(String planId, FineType type);

    /** The damage fines of a plan, as they were recorded at the inspection (SCRUM-60). */
    List<Fine> findByPlanIdAndTypeOrderByCreatedAtAscIdAsc(String planId, FineType type);

    /** Whether the ride has a fine of this type: its damage is recorded once (SCRUM-60). */
    boolean existsByRideIdAndType(String rideId, FineType type);

    boolean existsByUserIdAndStatus(String userId, FineStatus status);

    /**
     * A user's fines of one type in these states, locked until the transaction ends: the late-return ones are taken
     * from the deposit (BR-20), and a decision on their contest waits for it (SCRUM-63).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Fine> findByUserIdAndTypeAndStatusIn(String userId, FineType type, Collection<FineStatus> statuses);

    /** The fines whose contest is in this state, the oldest contest first: the client manager's queue (SCRUM-63). */
    List<Fine> findByContestStatusOrderByContestContestedAtAsc(ContestStatus status);

    /** Whether the user owes a fine that is not of this type, so it cannot be settled from the deposit. */
    boolean existsByUserIdAndStatusAndTypeNot(String userId, FineStatus status, FineType type);

    /** The fine, locked until the transaction ends, so two attempts of it are never opened at once (SCRUM-61). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from Fine f where f.id = :id")
    Optional<Fine> findByIdForUpdate(@Param("id") String id);

    /**
     * The fines in {@code status} of users with a card whose latest charge, if any, did not end in {@code stop}, and
     * whose type is not {@code excluded}: the sweep charges or reconciles them (SCRUM-61). Late-return fines are
     * excluded because BR-20 takes them from the plan deposit, never from the card (SCRUM-58).
     */
    @Query("""
        select f from Fine f
        where f.status = :status
          and f.type <> :excluded
          and exists (select c from PaymentCard c where c.userId = f.userId)
          and not exists (
            select p from Payment p where p.fineId = f.id and p.status = :stop
              and not exists (select later from Payment later where later.fineId = f.id and later.createdAt > p.createdAt))
        order by f.createdAt
        """)
    List<Fine> findOutstanding(@Param("status") FineStatus status, @Param("stop") PaymentStatus stop,
                               @Param("excluded") FineType excluded);
}
