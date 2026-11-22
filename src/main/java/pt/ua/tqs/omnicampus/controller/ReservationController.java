package pt.ua.tqs.omnicampus.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import pt.ua.tqs.omnicampus.repository.AppUserRepository;

@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    private final AppUserRepository userRepository;

    public ReservationController(AppUserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @GetMapping
    public List<Object> list(Authentication authentication, @RequestParam(required = false) String userId) {
        boolean admin = authentication.getAuthorities().stream()
            .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        // The token carries the email, so the caller's id is looked up from it.
        if (userId != null && !admin && !isOwnId(authentication.getName(), userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "cannot access another user's reservations");
        }
        return List.of();
    }

    private boolean isOwnId(String email, String userId) {
        return userRepository.findByEmail(email).map(u -> u.getId().equals(userId)).orElse(false);
    }
}
