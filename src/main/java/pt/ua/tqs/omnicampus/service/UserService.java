package pt.ua.tqs.omnicampus.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.UserGroup;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;

/** What other modules may ask the identity module about a user, so they never read its repository. */
@Service
public class UserService {

    private final AppUserRepository userRepository;

    public UserService(AppUserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * Whether a token issued to this email with this role still holds: the account is enabled and its role has not
     * changed since (SCRUM-69). Only the account's current role counts, so a demoted admin loses access at once.
     */
    @Transactional(readOnly = true)
    public boolean mayStillUse(String email, Role role) {
        return userRepository.findByEmail(email).map(user -> user.isEnabled() && user.getRole() == role).orElse(true);
    }

    /** The enabled technicians, by name (BR-31). */
    @Transactional(readOnly = true)
    public List<AppUser> technicians() {
        return userRepository.findByRoleAndEnabledTrueOrderByFullNameAscIdAsc(Role.TECHNICIAN);
    }

    /** Whether the user with this id is a technician (BR-31); an unknown user is a 404. */
    @Transactional(readOnly = true)
    public boolean isTechnician(String userId) {
        return userRepository.findById(userId).map(user -> user.getRole() == Role.TECHNICIAN)
            .orElseThrow(() -> new ResourceNotFoundException("user not found"));
    }

    /**
     * The id of the user signed in with this email, with their row locked until the caller's transaction ends: one
     * user's concurrent requests for a plan are serialised (BR-12).
     */
    @Transactional
    public String lockedIdOf(String email) {
        return userRepository.findByEmailForUpdate(email).map(user -> user.getId())
            .orElseThrow(() -> new ResourceNotFoundException("user not found"));
    }

    /** The id of the user signed in with this email (the subject of the JWT). */
    @Transactional(readOnly = true)
    public String idOf(String email) {
        return userRepository.findByEmail(email).map(user -> user.getId())
            .orElseThrow(() -> new ResourceNotFoundException("user not found"));
    }

    /** The group of the user signed in with this email (BR-04); an unknown account is a 404, as in {@link #idOf}. */
    @Transactional(readOnly = true)
    public UserGroup groupOf(String email) {
        return userRepository.findByEmail(email).map(user -> user.getUserGroup())
            .orElseThrow(() -> new ResourceNotFoundException("user not found"));
    }

    /** The full name of the user signed in with this email, recorded as the author of a rule change (BR-33). */
    @Transactional(readOnly = true)
    public String fullNameOf(String email) {
        return userRepository.findByEmail(email).map(user -> user.getFullName())
            .orElseThrow(() -> new ResourceNotFoundException("user not found"));
    }
}
