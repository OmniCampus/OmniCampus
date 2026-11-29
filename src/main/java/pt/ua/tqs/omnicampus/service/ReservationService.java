package pt.ua.tqs.omnicampus.service;

import java.util.List;

import org.springframework.stereotype.Service;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.ReservationAccessDeniedException;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;

@Service
public class ReservationService {

    private final AppUserRepository userRepository;

    public ReservationService(AppUserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public List<Object> list(String callerEmail, String userId) {
        AppUser caller = userRepository.findByEmail(callerEmail)
            .orElseThrow(ReservationAccessDeniedException::new);
        if (!caller.canReadReservationsOf(userId)) {
            throw new ReservationAccessDeniedException();
        }
        return List.of();
    }
}
