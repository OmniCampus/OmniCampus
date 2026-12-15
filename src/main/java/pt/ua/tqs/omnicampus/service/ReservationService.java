package pt.ua.tqs.omnicampus.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.InvalidRequestException;
import pt.ua.tqs.omnicampus.domain.NoShowRecorded;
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
 * through the payments module, also for rides. Cancelling and no-shows (SCRUM-48, BR-09) release the bike, and a
 * no-show is reported to the payments module for the fine of BR-21 (SCRUM-59).
 */
@Service
public class ReservationService {

    public static final String ACTIVE_RESERVATION = "user already has an active reservation or ride";
    /** BR-04: the bike type is not allowed for the group of the user who asked for it. */
    public static final String BIKE_TYPE_NOT_ALLOWED = "bike type not allowed for your group";
    private static final String ACTIVE_USER_INDEX = "uq_reservations_active_user";
    private static final String ACTIVE_BIKE_INDEX = "uq_reservations_active_bike";
    private static final Logger LOG = LoggerFactory.getLogger(ReservationService.class);

    private final ReservationRepository reservationRepository;
    private final RideRepository rideRepository;
    private final BikeRepository bikeRepository;
    private final AppUserRepository userRepository;
    private final ReservationRules rules;
    private final AvailabilityRules availability;
    private final FineService fines;
    private final ApplicationEventPublisher events;
    private final PolicyService policy;
    private final Clock clock;

    public ReservationService(ReservationRepository reservationRepository, RideRepository rideRepository,
                              BikeRepository bikeRepository, AppUserRepository userRepository, ReservationRules rules,
                              AvailabilityRules availability, FineService fines, ApplicationEventPublisher events,
                              PolicyService policy, Clock clock) {
        this.reservationRepository = reservationRepository;
        this.rideRepository = rideRepository;
        this.bikeRepository = bikeRepository;
        this.userRepository = userRepository;
        this.rules = rules;
        this.availability = availability;
        this.fines = fines;
        this.events = events;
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
        ReservationPeriod period;
        try {
            period = ReservationPeriod.of(request.start(), request.end(), now,
                policy.maxShortReservation(), rules.maxLeadTime());
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException(e.getMessage());
        }
        // A reservation the no-show check has not reached yet no longer holds the user (BR-09).
        confirmedOf(user.getId());
        if (hasActiveReservationOrRide(user.getId())) {
            throw new BusinessRuleViolationException(ACTIVE_RESERVATION);
        }
        // BR-23: checked when the reservation starts, through the one check of the payments module.
        fines.requireNoUnpaidFines(user.getId());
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
     * BR-23: a user with an unpaid fine can neither reserve nor start a ride, and the rule itself lives in the
     * payments module; both operations call it only when they start, so a ride in progress is never interrupted.
     */
    public void requireNoUnpaidFines(String userId) {
        fines.requireNoUnpaidFines(userId);
    }

    /** BR-04: the bike type must be allowed for the group of the user who is about to reserve or ride it. */
    public void requireBikeTypeAllowed(AppUser user, Bike bike) {
        if (!policy.allowedBikeTypes(user.getUserGroup()).contains(bike.getType())) {
            throw new BusinessRuleViolationException(BIKE_TYPE_NOT_ALLOWED);
        }
    }

    /**
     * The user's confirmed reservation, from which their ride starts (SCRUM-46). One not started within the
     * no-show time expires here, as the no-show check would, so the answer never depends on when the check last ran.
     */
    @Transactional
    public Optional<Reservation> confirmedOf(String userId) {
        Optional<Reservation> confirmed = reservationRepository.findByUserIdAndStatus(userId,
            ReservationStatus.CONFIRMED);
        Instant now = clock.instant();
        if (confirmed.isPresent() && confirmed.get().isOverdue(now, rules.noShowAfter())) {
            Reservation reservation = confirmed.get();
            expireAsNoShow(reservation, now);
            // Flushed before any new reservation of the user is inserted (uq_reservations_active_user).
            LOG.info("reservation {} of user {} expired as a no-show", reservation.getId(), userId);
            return Optional.empty();
        }
        return confirmed;
    }

    /**
     * The caller cancels their reservation before its start time, and its bike is free again (BR-09). Only the
     * reservation's user may cancel it. The user's lock orders this against their ride starting (see RideService).
     */
    @Transactional
    public ReservationResponse cancel(String email, String reservationId) {
        AppUser user = userRepository.findByEmailForUpdate(email)
            .orElseThrow(() -> new ResourceNotFoundException("user not found"));
        Reservation reservation = reservationRepository.findByIdWithBike(reservationId)
            .orElseThrow(() -> new ResourceNotFoundException("reservation not found"));
        if (!reservation.getUserId().equals(user.getId())) {
            throw new ReservationAccessDeniedException();
        }
        reservation.cancel(clock.instant());
        try {
            reservationRepository.saveAndFlush(reservation);
            bikeRepository.saveAndFlush(reservation.getBike());
        } catch (OptimisticLockingFailureException e) {
            // The bike changed since it was read, for instance by a ticket; the reservation is still CONFIRMED and
            // the user can try again.
            throw new BusinessRuleViolationException(Reservation.CHANGED_MEANWHILE);
        }
        LOG.info("reservation {} cancelled by user {}", reservation.getId(), user.getId());
        return ReservationResponse.of(reservation);
    }

    /** The confirmed reservations not started within the no-show time (BR-09), for {@link ReservationExpiryJob}. */
    @Transactional(readOnly = true)
    public List<String> overdueNoShows() {
        return reservationRepository.findIdsByStatusStartedBy(ReservationStatus.CONFIRMED,
            clock.instant().minus(rules.noShowAfter()));
    }

    /**
     * Expires one overdue reservation as NO_SHOW and releases its bike (BR-09), in a transaction of its own. It first
     * takes its user's lock, as reserving, cancelling and starting a ride do, and only then reads the reservation, so a
     * ride started meanwhile is never overwritten. Returns whether it expired.
     */
    @Transactional
    public boolean expireNoShow(String reservationId) {
        Optional<String> userId = reservationRepository.findUserIdById(reservationId);
        if (userId.isEmpty()) {
            return false;
        }
        userRepository.findByIdForUpdate(userId.get());
        Reservation reservation = reservationRepository.findByIdWithBike(reservationId)
            .orElseThrow(() -> new ResourceNotFoundException("reservation not found"));
        Instant now = clock.instant();
        if (!reservation.isOverdue(now, rules.noShowAfter())) {
            return false;
        }
        expireAsNoShow(reservation, now);
        LOG.info("reservation {} of user {} expired as a no-show", reservation.getId(), reservation.getUserId());
        return true;
    }

    /**
     * Expires the reservation as a NO_SHOW, frees its bike and reports it to the payments module for the fine of
     * BR-21, all in the caller's transaction (SCRUM-59). The count travels in the event, so payments never reads the
     * reservations repository.
     */
    private void expireAsNoShow(Reservation reservation, Instant now) {
        reservation.expire(now, rules.noShowAfter());
        reservationRepository.saveAndFlush(reservation);
        bikeRepository.saveAndFlush(reservation.getBike());
        long noShowsInWindow = reservationRepository.countByUserIdAndStatusAndStartAtGreaterThanEqual(
            reservation.getUserId(), ReservationStatus.NO_SHOW,
            clock.instant().minus(policy.noShowWindow()));
        events.publishEvent(new NoShowRecorded(reservation.getId(), reservation.getUserId(), noShowsInWindow));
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
