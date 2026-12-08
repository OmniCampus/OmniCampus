package pt.ua.tqs.omnicampus.payments.api;

import java.util.List;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.payments.application.FineService;

@Tag(name = OpenApiConfig.FINES)
@RestController
@RequestMapping("/api/fines")
public class FineController {

    private final FineService fines;

    public FineController(FineService fines) {
        this.fines = fines;
    }

    /** The caller's own fines (BR-02); paying and contesting them come with SCRUM-61 and SCRUM-63. */
    @GetMapping
    @Operation(summary = "List the caller's fines")
    public List<FineResponse> listOwn(Authentication authentication) {
        return fines.listOwn(authentication.getName());
    }

    /** BR-21: the caller's no-shows in the window the fine counts, and whether the second one already warned them. */
    @GetMapping("/no-shows")
    @Operation(summary = "Own no-shows in the fine window and whether the user has been warned")
    public NoShowStanding noShowStanding(Authentication authentication) {
        return fines.noShowStanding(authentication.getName());
    }
}
