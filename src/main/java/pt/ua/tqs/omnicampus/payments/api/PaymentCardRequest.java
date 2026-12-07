package pt.ua.tqs.omnicampus.payments.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The token the payment gateway gave for the user's card: never the card number (SCRUM-61). */
public record PaymentCardRequest(@NotBlank @Size(max = 64) @Pattern(regexp = "tok_[A-Za-z0-9_]+") String cardToken) {
}
