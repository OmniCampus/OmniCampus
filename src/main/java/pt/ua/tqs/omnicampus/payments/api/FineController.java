package pt.ua.tqs.omnicampus.payments.api;

import java.util.List;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.ua.tqs.omnicampus.payments.application.FineService;

@RestController
@RequestMapping("/api/fines")
public class FineController {

    private final FineService fines;

    public FineController(FineService fines) {
        this.fines = fines;
    }

    /** The caller's own fines (BR-02); paying and contesting them come with SCRUM-61 and SCRUM-63. */
    @GetMapping
    public List<FineResponse> listOwn(Authentication authentication) {
        return fines.listOwn(authentication.getName());
    }
}
