package pt.ua.tqs.omnicampus.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import jakarta.validation.Valid;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.dto.ReservationRequest;
import pt.ua.tqs.omnicampus.dto.ReservationResponse;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.service.ReservationService;

@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    private final AppUserRepository userRepository;
    private final ReservationService reservationService;

    public ReservationController(AppUserRepository userRepository, ReservationService reservationService) {
        this.userRepository = userRepository;
        this.reservationService = reservationService;
    }

    /** Reserves a bike for the caller, an end user (SCRUM-45). */
    @PostMapping
    public ResponseEntity<ReservationResponse> reserve(Authentication authentication,
                                                       @Valid @RequestBody ReservationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(reservationService.reserve(authentication.getName(), request));
    }

    /** The caller's reservations; an admin can ask for any user's with {@code userId} (BR-02). */
    @GetMapping
    public List<ReservationResponse> list(Authentication authentication, @RequestParam(required = false) String userId) {
        boolean admin = authentication.getAuthorities().stream()
            .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        // The token carries the email, so the caller's id is looked up from it.
        String callerId = userRepository.findByEmail(authentication.getName()).map(AppUser::getId).orElse(null);
        if (userId != null && !admin && !userId.equals(callerId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "cannot access another user's reservations");
        }
        String target = userId != null ? userId : callerId;
        return target == null ? List.of() : reservationService.listFor(target);
    }
}
