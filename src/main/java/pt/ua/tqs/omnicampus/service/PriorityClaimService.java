package pt.ua.tqs.omnicampus.service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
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
import pt.ua.tqs.omnicampus.dto.PriorityClaimReviewResponse;
import pt.ua.tqs.omnicampus.dto.PriorityDecisionRequest;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.repository.PriorityClaimRepository;

/** Priority claims (BR-03) and the tier they produce (BR-16). */
@Service
public class PriorityClaimService {

    public static final String DUPLICATE_CLAIM = "criterion already declared";
    public static final String REASON_REQUIRED = "rejection reason required";
    public static final String INVALID_DECISION = "invalid decision";
    public static final String ALREADY_DECIDED = "claim already decided";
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

    /**
     * The tier a user has now (BR-16), from their group and their verified claims only (BR-03): the tier a waiting-list
     * request is stored with when it is made (SCRUM-55).
     */
    @Transactional(readOnly = true)
    public PriorityTier tierOf(String userId) {
        AppUser user = userRepository.findById(userId)
            .orElseThrow(() -> new ResourceNotFoundException("user not found"));
        return PriorityTier.derive(user.getUserGroup(), verifiedCriteria(user.getId()));
    }

    private Set<PriorityCriterion> verifiedCriteria(String userId) {
        return claimRepository.findByUserIdOrderByDeclaredAt(userId).stream()
            .filter(claim -> claim.getStatus() == PriorityClaimStatus.VERIFIED)
            .map(PriorityClaim::getCriterion)
            .collect(Collectors.toSet());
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

    /** Declares one criterion for the caller; a rejected claim stays on record, so the caller gets a new one. */
    @Transactional
    public PriorityClaimResponse declare(String email, PriorityClaimRequest request) {
        AppUser user = require(email);
        // Only a pending or verified claim of the same criterion is a duplicate (BR-03).
        Optional<PriorityClaim> live = claimRepository.findByUserIdAndCriterionAndStatusNot(user.getId(),
            request.criterion(), PriorityClaimStatus.REJECTED);
        if (live.isPresent()) {
            throw new BusinessRuleViolationException(DUPLICATE_CLAIM);
        }
        try {
            PriorityClaim claim = claimRepository.saveAndFlush(PriorityClaim.declare(UUID.randomUUID().toString(),
                user.getId(), request.criterion(), clock.instant()));
            LOG.info("claim {} declared by user {}", claim.getId(), user.getId());
            return PriorityClaimResponse.of(claim);
        } catch (DataIntegrityViolationException e) {
            // Lost a race against a concurrent declaration of the same criterion (uq_priority_claims_live).
            throw new BusinessRuleViolationException(DUPLICATE_CLAIM);
        }
    }

    /** The claims in one state, pending by default: what the client manager has to review, with its claimant. */
    @Transactional(readOnly = true)
    public List<PriorityClaimReviewResponse> list(PriorityClaimStatus status) {
        List<PriorityClaim> found = claimRepository.findByStatusOrderByDeclaredAt(status);
        Map<String, AppUser> claimants = userRepository.findAllById(
                found.stream().map(PriorityClaim::getUserId).collect(Collectors.toSet()))
            .stream()
            .collect(Collectors.toMap(AppUser::getId, Function.identity()));
        return found.stream()
            .map(claim -> PriorityClaimReviewResponse.of(claim, claimants.get(claim.getUserId())))
            .toList();
    }

    /** Records the client manager's verdict; a rejection needs a reason and a decided claim stays decided (BR-03). */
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
        if (claim.getStatus() != PriorityClaimStatus.PENDING) {
            throw new BusinessRuleViolationException(ALREADY_DECIDED);
        }
        AppUser manager = require(managerEmail);
        claim.decide(request.decision(), reason, manager.getId(), clock.instant());
        try {
            claimRepository.saveAndFlush(claim);
        } catch (ObjectOptimisticLockingFailureException e) {
            // Another manager decided this claim first, so this verdict would overwrite theirs.
            throw new BusinessRuleViolationException(ALREADY_DECIDED);
        }
        LOG.info("claim {} {} by manager {}", claim.getId(), claim.getStatus(), manager.getId());
        return PriorityClaimResponse.of(claim);
    }

    private AppUser require(String email) {
        return userRepository.findByEmail(email)
            .orElseThrow(() -> new ResourceNotFoundException("user not found"));
    }
}
