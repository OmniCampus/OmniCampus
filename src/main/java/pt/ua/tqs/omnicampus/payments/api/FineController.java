package pt.ua.tqs.omnicampus.payments.api;

import java.util.List;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.payments.application.FineService;
import pt.ua.tqs.omnicampus.payments.application.PaymentService;

@Tag(name = OpenApiConfig.FINES)
@RestController
@RequestMapping("/api/fines")
public class FineController {

    private final FineService fines;
    private final PaymentService payments;

    public FineController(FineService fines, PaymentService payments) {
        this.fines = fines;
        this.payments = payments;
    }

    /** The caller pays one of their unpaid fines with their registered card (SCRUM-61, BR-25). */
    @PostMapping("/{id}/payment")
    @Operation(summary = "Pay one of the caller's fines with their registered card (end user)")
    public FineResponse pay(Authentication authentication, @PathVariable String id) {
        return payments.payFine(authentication.getName(), id);
    }

    /** The caller's own fines (BR-02); contesting them comes with SCRUM-63. */
    @GetMapping
    @Operation(summary = "List the caller's fines")
    public List<FineResponse> listOwn(Authentication authentication) {
        return fines.listOwn(authentication.getName());
    }
}
