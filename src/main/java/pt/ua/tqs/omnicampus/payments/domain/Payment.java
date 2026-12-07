package pt.ua.tqs.omnicampus.payments.domain;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One attempt to charge a fine through the payment gateway (SCRUM-61), kept whatever its result. */
@Entity
@Table(name = "payments")
public class Payment {

    @Id
    private String id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "fine_id", nullable = false)
    private String fineId;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(name = "idempotency_key", nullable = false)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Payment() {
    }

    public Payment(String id, Fine fine, String idempotencyKey, Instant createdAt) {
        this.id = id;
        this.userId = fine.getUserId();
        this.fineId = fine.getId();
        this.amount = fine.getAmount();
        this.idempotencyKey = idempotencyKey;
        this.status = PaymentStatus.PENDING;
        this.createdAt = createdAt;
    }

    /** The answer of the gateway to this attempt. */
    public void settle(PaymentStatus outcome) {
        this.status = outcome;
    }

    /** Whether the gateway may still have taken the charge: the key is reconciled, never charged again (BR-25). */
    public boolean isOpen() {
        return status == PaymentStatus.PENDING || status == PaymentStatus.NO_ANSWER;
    }

    public String getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public String getFineId() {
        return fineId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
