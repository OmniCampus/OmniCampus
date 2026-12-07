package pt.ua.tqs.omnicampus.payments.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.payments.domain.Payment;
import pt.ua.tqs.omnicampus.payments.domain.PaymentStatus;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, String> {

    long countByFineIdAndStatus(String fineId, PaymentStatus status);
}
