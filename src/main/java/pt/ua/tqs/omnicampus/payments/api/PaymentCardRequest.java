package pt.ua.tqs.omnicampus.payments.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The token the payment gateway gave for the user's card: never the card number (SCRUM-61). A gateway token starts
 * with a letter (as in {@code tok_...} or {@code pm_...}) and has no spaces, while a card number is digits only,
 * spaced or not, so a card number typed instead of a token is refused and never stored.
 */
public record PaymentCardRequest(
    @NotBlank @Size(max = 64) @Pattern(regexp = PaymentCardRequest.GATEWAY_TOKEN) String cardToken) {

    /** A letter, then letters, digits, underscores or dashes. */
    public static final String GATEWAY_TOKEN = "[A-Za-z][A-Za-z0-9_-]*";
}
