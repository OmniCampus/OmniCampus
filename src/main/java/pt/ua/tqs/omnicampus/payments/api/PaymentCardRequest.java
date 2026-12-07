package pt.ua.tqs.omnicampus.payments.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The token the payment gateway gave for the user's card: never the card number (SCRUM-61). Only the characters of a
 * gateway token are accepted, so a card number typed instead of a token is refused.
 */
public record PaymentCardRequest(@NotBlank @Size(max = 64) @Pattern(regexp = "[A-Za-z0-9_-]+") String cardToken) {
}
