package pt.ua.tqs.omnicampus.service;

import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.PriorityClaim;
import pt.ua.tqs.omnicampus.domain.PriorityClaimStatus;
import pt.ua.tqs.omnicampus.domain.PriorityCriterion;
import pt.ua.tqs.omnicampus.domain.PriorityTier;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.dto.MyProfileResponse;
import pt.ua.tqs.omnicampus.dto.PriorityClaimRequest;
import pt.ua.tqs.omnicampus.dto.PriorityClaimResponse;
import pt.ua.tqs.omnicampus.dto.PriorityDecisionRequest;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.repository.PriorityClaimRepository;

/** Priority claims (BR-03) and the tier they produce (BR-16). */
@Service
public class PriorityClaimService {

    public static final String DUPLICATE_CLAIM = "criterion already declared";
    public static final String REASON_REQUIRED = "rejection reason required";
    public static final String INVALID_DECISION = "invalid decision";
    private static final Logger LOG = LoggerFactory.getLogger(PriorityClaimService.class);

    private final AppUserRepository userRepository;
    private final PriorityClaimRepository claimRepository;
    private final Clock clock;

    public PriorityClaimService(AppUserRepository userRepository, PriorityClaimRepository claimRepository,
                                Clock clock) {
        this.userRepository = userRepository;
        this.claimRepository = claimRepository;
        this.clock = clock;
    }

    /** The caller's own profile: their group, every claim they made and the tier those claims give them. */
    @Transactional(readOnly = true)
    public MyProfileResponse profileOf(String email) {
        AppUser user = require(email);
        List<PriorityClaim> own = claimRepository.findByUserIdOrderByDeclaredAt(user.getId());
        // Only verified claims count; a pending or rejected one leaves the user in their group's tier (BR-03).
        Set<PriorityCriterion> verified = own.stream()
            .filter(claim -> claim.getStatus() == PriorityClaimStatus.VERIFIED)
            .map(PriorityClaim::getCriterion)
            .collect(Collectors.toSet());
        return MyProfileResponse.of(user, PriorityTier.derive(user.getUserGroup(), verified),
            own.stream().map(PriorityClaimResponse::of).toList());
    }

    /** Declares one criterion for the caller; each criterion is declared once (the database also enforces it). */
    @Transactional
    public PriorityClaimResponse declare(String email, PriorityClaimRequest request) {
        AppUser user = require(email);
        if (claimRepository.existsByUserIdAndCriterion(user.getId(), request.criterion())) {
            throw new BusinessRuleViolationException(DUPLICATE_CLAIM);
        }
        try {
            PriorityClaim claim = claimRepository.saveAndFlush(PriorityClaim.declare(UUID.randomUUID().toString(),
                user.getId(), request.criterion(), clock.instant()));
            LOG.info("claim {} declared by user {}", claim.getId(), user.getId());
            return PriorityClaimResponse.of(claim);
        } catch (DataIntegrityViolationException e) {
            String cause = NestedExceptionUtils.getMostSpecificCause(e).getMessage();
            if (cause == null || !cause.contains("uq_priority_claims_user_criterion")) {
                throw e;
            }
            // Lost a race against a concurrent declaration of the same criterion.
            throw new BusinessRuleViolationException(DUPLICATE_CLAIM);
        }
    }

    /** The claims in one state, pending by default: what the client manager has to review. */
    @Transactional(readOnly = true)
    public List<PriorityClaimResponse> list(PriorityClaimStatus status) {
        return claimRepository.findByStatusOrderByDeclaredAt(status).stream()
            .map(PriorityClaimResponse::of)
            .toList();
    }

    /** Records the client manager's verdict; a rejection needs a reason (BR-03). */
    @Transactional
    public PriorityClaimResponse decide(String managerEmail, String claimId, PriorityDecisionRequest request) {
        if (request.decision() == PriorityClaimStatus.PENDING) {
            throw new BusinessRuleViolationException(INVALID_DECISION);
        }
        String reason = request.reason() == null || request.reason().isBlank() ? null : request.reason().trim();
        if (request.decision() == PriorityClaimStatus.REJECTED && reason == null) {
            throw new BusinessRuleViolationException(REASON_REQUIRED);
        }
        PriorityClaim claim = claimRepository.findById(claimId)
            .orElseThrow(() -> new ResourceNotFoundException("priority claim not found"));
        AppUser manager = require(managerEmail);
        claim.decide(request.decision(), reason, manager.getId(), clock.instant());
        LOG.info("claim {} {} by manager {}", claim.getId(), claim.getStatus(), manager.getId());
        return PriorityClaimResponse.of(claim);
    }

    private AppUser require(String email) {
        return userRepository.findByEmail(email)
            .orElseThrow(() -> new ResourceNotFoundException("user not found"));
    }
}
