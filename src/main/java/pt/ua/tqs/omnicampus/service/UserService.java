package pt.ua.tqs.omnicampus.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;

/** What other modules may ask the identity module about a user, so they never read its repository. */
@Service
public class UserService {

    private final AppUserRepository userRepository;

    public UserService(AppUserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /** The id of the user signed in with this email (the subject of the JWT). */
    @Transactional(readOnly = true)
    public String idOf(String email) {
        return userRepository.findByEmail(email).map(user -> user.getId())
            .orElseThrow(() -> new ResourceNotFoundException("user not found"));
    }
}
