package pt.ua.tqs.omnicampus.payments.api;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.payments.application.PaymentService;

/** The caller's payments (SCRUM-61, BR-25): their card, and paying their fines with it. */
@Tag(name = OpenApiConfig.PAYMENTS)
@RestController
public class PaymentController {

    private final PaymentService payments;

    public PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    /** The caller pays one of their unpaid fines with their registered card. */
    @PostMapping("/api/fines/{id}/payment")
    @Operation(summary = "Pay one of the caller's fines with their registered card (end user)")
    public FineResponse pay(Authentication authentication, @PathVariable String id) {
        return payments.payFine(authentication.getName(), id);
    }

    /** The caller registers their card with the payment gateway's token; their fines are charged to it. */
    @PutMapping("/api/me/payment-card")
    @Operation(summary = "Register the caller's card by its payment gateway token (end user)")
    public ResponseEntity<Void> register(Authentication authentication, @Valid @RequestBody PaymentCardRequest request) {
        payments.registerCard(authentication.getName(), request.cardToken());
        return ResponseEntity.noContent().build();
    }
}
