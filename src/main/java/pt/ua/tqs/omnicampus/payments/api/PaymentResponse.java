package pt.ua.tqs.omnicampus.payments.api;

import java.math.BigDecimal;
import java.time.Instant;

import pt.ua.tqs.omnicampus.payments.domain.Payment;
import pt.ua.tqs.omnicampus.payments.domain.PaymentKind;
import pt.ua.tqs.omnicampus.payments.domain.PaymentStatus;

/** One attempt to charge or refund the user, for a fine or for a plan: exactly one of the two ids is set. */
public record PaymentResponse(String id, PaymentKind kind, BigDecimal amount, String fineId, String planId,
                              PaymentStatus status, Instant createdAt) {

    public static PaymentResponse of(Payment payment) {
        return new PaymentResponse(payment.getId(), payment.getKind(), payment.getAmount(), payment.getFineId(),
            payment.getPlanId(), payment.getStatus(), payment.getCreatedAt());
    }
}
