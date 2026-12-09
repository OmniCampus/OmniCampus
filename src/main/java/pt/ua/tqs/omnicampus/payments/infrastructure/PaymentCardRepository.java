package pt.ua.tqs.omnicampus.payments.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.payments.domain.PaymentCard;

@Repository
public interface PaymentCardRepository extends JpaRepository<PaymentCard, String> {
}
