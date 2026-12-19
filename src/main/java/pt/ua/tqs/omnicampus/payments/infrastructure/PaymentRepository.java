package pt.ua.tqs.omnicampus.payments.infrastructure;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.payments.domain.Payment;
import pt.ua.tqs.omnicampus.payments.domain.PaymentKind;
import pt.ua.tqs.omnicampus.payments.domain.PaymentStatus;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, String> {

    /** Every charge and refund of a user, whatever its result, for their dashboard (SCRUM-68, BR-02). */
    List<Payment> findByUserIdOrderByCreatedAtDesc(String userId);

    /** The latest attempt to charge a fine, whose key decides the next step (SCRUM-61, BR-25). */
    Optional<Payment> findFirstByFineIdOrderByCreatedAtDesc(String fineId);

    /** The latest attempt of this kind for a fine: its refund is asked for once (SCRUM-63, BR-25). */
    Optional<Payment> findFirstByFineIdAndKindOrderByCreatedAtDesc(String fineId, PaymentKind kind);

    /** How many attempts of this kind a fine already had, so a new one gets the next key. */
    long countByFineIdAndKind(String fineId, PaymentKind kind);

    /** How many attempts a fine already had, so a new charge gets the next key. */
    long countByFineId(String fineId);

    /** The latest attempt to charge a plan or to refund its deposit (SCRUM-52, BR-25). */
    Optional<Payment> findFirstByPlanIdAndKindOrderByCreatedAtDesc(String planId, PaymentKind kind);

    /** The latest authorised charge of a fine, whose gateway reference a refund needs. */
    Optional<Payment> findFirstByFineIdAndKindAndStatusOrderByCreatedAtDesc(String fineId, PaymentKind kind,
                                                                           PaymentStatus status);

    /** The latest authorised charge of a plan, whose gateway reference its deposit refund needs. */
    Optional<Payment> findFirstByPlanIdAndKindAndStatusOrderByCreatedAtDesc(String planId, PaymentKind kind,
                                                                           PaymentStatus status);

    /** How many attempts a plan already had of this kind, so a new one gets the next key. */
    long countByPlanIdAndKind(String planId, PaymentKind kind);
}
