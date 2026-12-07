package pt.ua.tqs.omnicampus.payments.api;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.payments.application.PaymentService;

@Tag(name = OpenApiConfig.FINES)
@RestController
@RequestMapping("/api/me/payment-card")
public class PaymentCardController {

    private final PaymentService payments;

    public PaymentCardController(PaymentService payments) {
        this.payments = payments;
    }

    /** The caller registers their card with the payment gateway's token; their fines are charged to it (SCRUM-61). */
    @PutMapping
    @Operation(summary = "Register the caller's card by its payment gateway token (end user)")
    public ResponseEntity<Void> register(Authentication authentication, @Valid @RequestBody PaymentCardRequest request) {
        payments.registerCard(authentication.getName(), request.cardToken());
        return ResponseEntity.noContent().build();
    }
}
