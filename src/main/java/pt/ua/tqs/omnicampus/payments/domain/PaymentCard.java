package pt.ua.tqs.omnicampus.payments.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * The card a user registered with the payment gateway (SCRUM-61): only the gateway's token for it, never card data.
 * A user has at most one; registering another replaces it.
 */
@Entity
@Table(name = "payment_cards")
public class PaymentCard {

    @Id
    @Column(name = "user_id")
    private String userId;

    @Column(name = "card_token", nullable = false)
    private String cardToken;

    @Column(name = "registered_at", nullable = false)
    private Instant registeredAt;

    @Column(name = "customer_id")
    private String customerId;

    protected PaymentCard() {
    }

    public PaymentCard(String userId, String cardToken, Instant registeredAt) {
        this(userId, null, cardToken, registeredAt);
    }

    public PaymentCard(String userId, String customerId, String cardToken, Instant registeredAt) {
        this.userId = userId;
        this.customerId = customerId;
        this.cardToken = cardToken;
        this.registeredAt = registeredAt;
    }

    public String getCustomerId() {
        return customerId;
    }

    public String getUserId() {
        return userId;
    }

    public String getCardToken() {
        return cardToken;
    }

    public Instant getRegisteredAt() {
        return registeredAt;
    }
}
