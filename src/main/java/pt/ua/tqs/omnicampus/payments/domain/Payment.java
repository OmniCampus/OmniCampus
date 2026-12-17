package pt.ua.tqs.omnicampus.payments.domain;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One attempt to charge a fine or a plan through the payment gateway, or to return a plan's deposit (SCRUM-61,
 * SCRUM-52), kept whatever its result.
 */
@Entity
@Table(name = "payments")
public class Payment {

    @Id
    private String id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "fine_id")
    private String fineId;

    @Column(name = "plan_id")
    private String planId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentKind kind;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(name = "idempotency_key", nullable = false)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "gateway_reference")
    private String gatewayReference;

    @Column(name = "payment_method")
    private String paymentMethod;

    protected Payment() {
    }

    public Payment(String id, Fine fine, String paymentMethod, String idempotencyKey, Instant createdAt) {
        this.id = id;
        this.userId = fine.getUserId();
        this.fineId = fine.getId();
        this.kind = PaymentKind.CHARGE;
        this.amount = fine.getAmount();
        this.paymentMethod = paymentMethod;
        this.idempotencyKey = idempotencyKey;
        this.status = PaymentStatus.PENDING;
        this.createdAt = createdAt;
    }

    /** An attempt to charge a plan's price and deposit, or to refund its deposit (SCRUM-52, BR-14). */
    public static Payment forPlan(String id, String userId, String planId, BigDecimal amount, PaymentKind kind,
                                  String paymentMethod, String idempotencyKey, Instant createdAt) {
        Payment payment = new Payment();
        payment.id = id;
        payment.userId = userId;
        payment.planId = planId;
        payment.kind = kind;
        payment.amount = amount;
        payment.paymentMethod = paymentMethod;
        payment.idempotencyKey = idempotencyKey;
        payment.status = PaymentStatus.PENDING;
        payment.createdAt = createdAt;
        return payment;
    }

    /** An attempt to give a paid fine back, after its contest was accepted (SCRUM-63, BR-24). */
    public static Payment refundOf(String id, Fine fine, String paymentMethod, String idempotencyKey,
                                   Instant createdAt) {
        Payment payment = new Payment(id, fine, paymentMethod, idempotencyKey, createdAt);
        payment.kind = PaymentKind.REFUND;
        return payment;
    }

    /** The answer of the gateway to this attempt. */
    public void settle(PaymentStatus outcome) {
        this.status = outcome;
    }

    /** Keeps the gateway's id for this attempt, so a refund or reconciliation finds the same object. */
    public void recordReference(String reference) {
        if (reference != null) {
            this.gatewayReference = reference;
        }
    }

    public String getGatewayReference() {
        return gatewayReference;
    }

    public String getPaymentMethod() {
        return paymentMethod;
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

    public String getPlanId() {
        return planId;
    }

    public PaymentKind getKind() {
        return kind;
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
