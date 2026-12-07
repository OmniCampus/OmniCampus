package pt.ua.tqs.omnicampus.payments.infrastructure;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;

import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.FineStatus;

@Repository
public interface FineRepository extends JpaRepository<Fine, String> {

    List<Fine> findByUserIdOrderByCreatedAtDesc(String userId);

    boolean existsByUserIdAndStatus(String userId, FineStatus status);

    /** The fine, locked until the transaction ends, so two attempts of it are never opened at once (SCRUM-61). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from Fine f where f.id = :id")
    Optional<Fine> findByIdForUpdate(@Param("id") String id);

    /** The fines of users with a card that were never sent to the gateway: the sweep charges them (SCRUM-61). */
    @Query("""
        select f from Fine f
        where f.status = :status
          and exists (select c from PaymentCard c where c.userId = f.userId)
          and not exists (select p from Payment p where p.fineId = f.id)
        order by f.createdAt
        """)
    List<Fine> findOutstanding(@Param("status") FineStatus status);
}
