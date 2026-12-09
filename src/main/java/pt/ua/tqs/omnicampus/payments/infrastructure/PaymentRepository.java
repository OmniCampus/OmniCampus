package pt.ua.tqs.omnicampus.payments.infrastructure;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.payments.domain.Payment;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, String> {

    /** The latest attempt to charge a fine, whose key decides the next step (SCRUM-61, BR-25). */
    Optional<Payment> findFirstByFineIdOrderByCreatedAtDesc(String fineId);

    /** How many attempts a fine already had, so a new charge gets the next key. */
    long countByFineId(String fineId);
}
