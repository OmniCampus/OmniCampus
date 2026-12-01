package pt.ua.tqs.omnicampus.service;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.EmailAlreadyInUseException;
import pt.ua.tqs.omnicampus.domain.EmailDomainNotAllowedException;
import pt.ua.tqs.omnicampus.domain.InvalidCredentialsException;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.UserGroup;
import pt.ua.tqs.omnicampus.dto.AuthResponse;
import pt.ua.tqs.omnicampus.dto.LoginRequest;
import pt.ua.tqs.omnicampus.dto.RegisterRequest;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

@Service
public class AuthService {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider tokenProvider;
    private final Set<String> allowedDomains;
    private final String dummyPasswordHash;

    public AuthService(
        AppUserRepository userRepository,
        PasswordEncoder passwordEncoder,
        JwtTokenProvider tokenProvider,
        @Value("${app.registration.allowed-domains}") String allowedDomains
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenProvider = tokenProvider;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
        this.allowedDomains = Arrays.stream(allowedDomains.split(","))
            .map(String::trim)
            .map(domain -> domain.toLowerCase(Locale.ROOT))
            .filter(domain -> !domain.isEmpty())
            .collect(Collectors.toSet());
    }

    /** Fails at startup instead of rejecting every registration (not in the constructor: SpotBugs CT_CONSTRUCTOR_THROW). */
    @PostConstruct
    public void checkAllowedDomains() {
        if (allowedDomains.isEmpty()) {
            throw new IllegalStateException("app.registration.allowed-domains lists no domain");
        }
    }

    public AuthResponse register(RegisterRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);

        if (userRepository.existsByEmail(email)) {
            throw new EmailAlreadyInUseException();
        }

        String domain = email.substring(email.lastIndexOf('@') + 1);
        if (!allowedDomains.contains(domain)) {
            throw new EmailDomainNotAllowedException();
        }

        AppUser user = new AppUser(
            UUID.randomUUID().toString(),
            email,
            passwordEncoder.encode(request.password()),
            request.fullName(),
            Role.END_USER,
            // A staff member may register as a student and gain tier 3 over 4 (BR-16); the claim itself still needs
            // the client manager (BR-03).
            // shortcut: the group is self-declared and cannot be corrected, upgrade when a verified group lands with BR-03
            request.group() == null ? UserGroup.STUDENT : request.group()
        );
        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            String cause = NestedExceptionUtils.getMostSpecificCause(e).getMessage();
            if (cause == null || !cause.contains("app_users_email_key")) {
                throw e;
            }
            // Lost a race against a concurrent registration of the same email.
            throw new EmailAlreadyInUseException();
        }

        String token = tokenProvider.generateToken(user.getEmail(), user.getRole());
        return new AuthResponse(token, user.getId(), user.getEmail(), user.getFullName(), user.getRole());
    }

    public AuthResponse login(LoginRequest request) {
        Optional<AppUser> found = userRepository.findByEmail(request.email().trim().toLowerCase(Locale.ROOT));
        // An unknown email is checked against a dummy hash, so the bcrypt time does not reveal which emails exist.
        boolean passwordMatches = passwordEncoder.matches(
            request.password(), found.map(AppUser::getPasswordHash).orElse(dummyPasswordHash));

        // Same generic message for every failure: do not leak which one it was.
        if (found.isEmpty() || !passwordMatches || !found.get().isEnabled()) {
            throw new InvalidCredentialsException();
        }
        AppUser user = found.get();

        String token = tokenProvider.generateToken(user.getEmail(), user.getRole());
        return new AuthResponse(token, user.getId(), user.getEmail(), user.getFullName(), user.getRole());
    }
}
