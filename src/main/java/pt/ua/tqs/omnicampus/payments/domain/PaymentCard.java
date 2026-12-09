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

    protected PaymentCard() {
    }

    public PaymentCard(String userId, String cardToken, Instant registeredAt) {
        this.userId = userId;
        this.cardToken = cardToken;
        this.registeredAt = registeredAt;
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
