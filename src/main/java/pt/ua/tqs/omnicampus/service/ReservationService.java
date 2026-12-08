package pt.ua.tqs.omnicampus.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.Reservation;
import pt.ua.tqs.omnicampus.domain.ReservationAccessDeniedException;
import pt.ua.tqs.omnicampus.domain.ReservationPeriod;
import pt.ua.tqs.omnicampus.domain.ReservationStatus;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.RideStatus;
import pt.ua.tqs.omnicampus.dto.ReservationRequest;
import pt.ua.tqs.omnicampus.dto.ReservationResponse;
import pt.ua.tqs.omnicampus.payments.application.FineService;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.ReservationRepository;
import pt.ua.tqs.omnicampus.repository.RideRepository;

/**
 * Short reservations (SCRUM-45): BR-04 through the bike, BR-06 through the period, BR-07 and BR-08 here, and BR-23
 * through the payments module, also for rides.
 */
@Service
public class ReservationService {

    public static final String ACTIVE_RESERVATION = "user already has an active reservation or ride";
    /** BR-04: the bike type is not allowed for the group of the user who asked for it. */
    public static final String BIKE_TYPE_NOT_ALLOWED = "bike type not allowed for your group";
    private static final String ACTIVE_USER_INDEX = "uq_reservations_active_user";
    private static final String ACTIVE_BIKE_INDEX = "uq_reservations_active_bike";

    private final ReservationRepository reservationRepository;
    private final RideRepository rideRepository;
    private final BikeRepository bikeRepository;
    private final AppUserRepository userRepository;
    private final ReservationRules rules;
    private final AvailabilityRules availability;
    private final FineService fines;
    private final PolicyService policy;
    private final Clock clock;

    public ReservationService(ReservationRepository reservationRepository, RideRepository rideRepository,
                              BikeRepository bikeRepository, AppUserRepository userRepository, ReservationRules rules,
                              AvailabilityRules availability, FineService fines, PolicyService policy, Clock clock) {
        this.reservationRepository = reservationRepository;
        this.rideRepository = rideRepository;
        this.bikeRepository = bikeRepository;
        this.userRepository = userRepository;
        this.rules = rules;
        this.availability = availability;
        this.fines = fines;
        this.policy = policy;
        this.clock = clock;
    }

    /**
     * Reserves a bike for the caller. Concurrent requests for the same bike or by the same user are decided by the
     * bike's version and by the partial unique indexes, flushed here so the loser gets a 409, not a 500.
     */
    @Transactional
    public ReservationResponse reserve(String email, ReservationRequest request) {
        // The lock keeps this user's reservations and rides apart (BR-07); see RideService.
        AppUser user = userRepository.findByEmailForUpdate(email)
            .orElseThrow(() -> new ResourceNotFoundException("user not found"));
        Instant now = clock.instant();
        ReservationPeriod period = ReservationPeriod.of(request.start(), request.end(), now,
            policy.maxShortReservation(), rules.maxLeadTime());
        if (hasActiveReservationOrRide(user.getId())) {
            throw new BusinessRuleViolationException(ACTIVE_RESERVATION);
        }
        requireNoUnpaidFines(user.getId());
        Bike bike = bikeRepository.findById(request.bikeId())
            .orElseThrow(() -> new ResourceNotFoundException("bike not found"));
        requireBikeTypeAllowed(user, bike);
        bike.reserve(availability.at(now));
        Reservation reservation = Reservation.confirm(UUID.randomUUID().toString(), user.getId(), bike, period, now);
        try {
            bikeRepository.saveAndFlush(bike);
            reservationRepository.saveAndFlush(reservation);
        } catch (OptimisticLockingFailureException e) {
            // Another reservation changed the bike since it was read.
            throw new BusinessRuleViolationException(Bike.NOT_AVAILABLE);
        } catch (DataIntegrityViolationException e) {
            String cause = NestedExceptionUtils.getMostSpecificCause(e).getMessage();
            if (cause != null && cause.contains(ACTIVE_USER_INDEX)) {
                throw new BusinessRuleViolationException(ACTIVE_RESERVATION);
            }
            if (cause != null && cause.contains(ACTIVE_BIKE_INDEX)) {
                throw new BusinessRuleViolationException(Bike.NOT_AVAILABLE);
            }
            throw e;
        }
        return ReservationResponse.of(reservation);
    }

    /**
     * BR-23: a user with an unpaid fine can neither reserve nor start a ride. It is checked only when one of them
     * starts, so a ride in progress is never interrupted.
     */
    public void requireNoUnpaidFines(String userId) {
        if (fines.hasUnpaidFines(userId)) {
            throw new BusinessRuleViolationException(FineService.UNPAID_FINES);
        }
    }

    /** BR-04: the bike type must be allowed for the group of the user who is about to reserve or ride it. */
    public void requireBikeTypeAllowed(AppUser user, Bike bike) {
        if (!policy.allowedBikeTypes(user.getUserGroup()).contains(bike.getType())) {
            throw new BusinessRuleViolationException(BIKE_TYPE_NOT_ALLOWED);
        }
    }

    /** The user's confirmed reservation, from which their ride starts (SCRUM-46). */
    public Optional<Reservation> confirmedOf(String userId) {
        return reservationRepository.findByUserIdAndStatus(userId, ReservationStatus.CONFIRMED);
    }

    /** BR-07: a user has at most one active short reservation or ride. */
    private boolean hasActiveReservationOrRide(String userId) {
        return reservationRepository.existsByUserIdAndStatus(userId, ReservationStatus.CONFIRMED)
            || rideRepository.existsByUserIdAndStatus(userId, RideStatus.IN_PROGRESS);
    }

    /**
     * The caller's reservations, or those of {@code userId}: users read only their own, admins anyone's (BR-02). An
     * unknown caller is refused rather than served someone else's data.
     */
    @Transactional(readOnly = true)
    public List<ReservationResponse> list(String callerEmail, String userId) {
        AppUser caller = userRepository.findByEmail(callerEmail).orElseThrow(ReservationAccessDeniedException::new);
        if (!caller.canReadReservationsOf(userId)) {
            throw new ReservationAccessDeniedException();
        }
        return listFor(userId == null ? caller.getId() : userId);
    }

    /** The reservations of one user, the latest first. */
    @Transactional(readOnly = true)
    public List<ReservationResponse> listFor(String userId) {
        return reservationRepository.findByUserIdWithBike(userId).stream().map(ReservationResponse::of).toList();
    }
}
