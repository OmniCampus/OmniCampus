package pt.ua.tqs.omnicampus.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.Reservation;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.Ride;
import pt.ua.tqs.omnicampus.domain.RideAccessDeniedException;
import pt.ua.tqs.omnicampus.domain.RideEnded;
import pt.ua.tqs.omnicampus.domain.RideStatus;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.dto.EndRideRequest;
import pt.ua.tqs.omnicampus.dto.RideRequest;
import pt.ua.tqs.omnicampus.dto.RideResponse;
import pt.ua.tqs.omnicampus.plans.application.ActivePlan;
import pt.ua.tqs.omnicampus.plans.application.PlanService;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.RideRepository;

/**
 * Rides (SCRUM-46): BR-04 and BR-08 through the bike and the reservation rules, BR-07 here, with the user's row locked
 * as for reservations, and BR-23 through the reservations.
 */
@Service
public class RideService {

    private static final String ACTIVE_USER_INDEX = "uq_rides_active_user";
    private static final String ACTIVE_BIKE_INDEX = "uq_rides_active_bike";

    private final RideRepository rideRepository;
    private final ReservationService reservations;
    private final BikeRepository bikeRepository;
    private final AppUserRepository userRepository;
    private final ReservationRules rules;
    private final AvailabilityRules availability;
    private final TerminalService terminalService;
    private final PlanService plans;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public RideService(RideRepository rideRepository, ReservationService reservations,
                       BikeRepository bikeRepository, AppUserRepository userRepository, ReservationRules rules,
                       AvailabilityRules availability, TerminalService terminalService, PlanService plans,
                       ApplicationEventPublisher events, Clock clock) {
        this.rideRepository = rideRepository;
        this.reservations = reservations;
        this.bikeRepository = bikeRepository;
        this.userRepository = userRepository;
        this.rules = rules;
        this.availability = availability;
        this.terminalService = terminalService;
        this.plans = plans;
        this.events = events;
        this.clock = clock;
    }

    /**
     * Starts a ride for the caller. With a confirmed reservation of this bike, the ride is that reservation and must
     * end by the end of its period; the holder of a plan of this bike rides it until the plan ends (BR-13);
     * otherwise it is an immediate use of an available bike, due after the maximum duration of a short reservation
     * (BR-06). A user with another reservation or a ride in progress is refused, and so is a user with an unpaid
     * fine (BR-23).
     */
    @Transactional
    public RideResponse start(String email, RideRequest request) {
        AppUser user = userRepository.findByEmailForUpdate(email)
            .orElseThrow(() -> new ResourceNotFoundException("user not found"));
        if (rideRepository.existsByUserIdAndStatus(user.getId(), RideStatus.IN_PROGRESS)) {
            throw new BusinessRuleViolationException(ReservationService.ACTIVE_RESERVATION);
        }
        // A no-show expires first, committed on its own, so its fine is seen by the check below (BR-09, BR-23).
        Optional<Reservation> reservation = reservations.confirmedOf(user.getId());
        reservations.requireNoUnpaidFines(user.getId());
        Bike bike = bikeRepository.findById(request.bikeId())
            .orElseThrow(() -> new ResourceNotFoundException("bike not found"));
        reservations.requireBikeTypeAllowed(user, bike);
        Terminal from = bike.getTerminal();
        Instant now = clock.instant();
        Ride ride;
        Optional<ActivePlan> plan = plans.activePlanOf(user.getId(), bike.getId());
        if (reservation.isPresent()) {
            ride = startReserved(user, bike, from, reservation.get(), now);
        } else if (plan.isPresent()) {
            // A plan holder rides their bike without a reservation (BR-13).
            bike.startReservedRide();
            ride = Ride.startPlanRide(UUID.randomUUID().toString(), user.getId(), bike, from, plan.get().planId(), now,
                plan.get().endsAt());
        } else {
            bike.startRide(availability.at(now));
            ride = Ride.start(UUID.randomUUID().toString(), user.getId(), bike, from, null, now,
                now.plus(rules.maxDuration()));
        }
        save(bike, ride);
        return RideResponse.of(ride);
    }

    private static Ride startReserved(AppUser user, Bike bike, Terminal from, Reservation reservation, Instant now) {
        if (!reservation.getBike().getId().equals(bike.getId())) {
            // The user's reservation is for another bike (BR-07).
            throw new BusinessRuleViolationException(ReservationService.ACTIVE_RESERVATION);
        }
        reservation.start(now);
        bike.startReservedRide();
        return Ride.start(UUID.randomUUID().toString(), user.getId(), bike, from, reservation.getId(), now,
            reservation.getEndAt());
    }

    /** Flushed here so that the loser of a concurrent start gets a 409, not a 500 (BR-07, BR-08). */
    private void save(Bike bike, Ride ride) {
        try {
            bikeRepository.saveAndFlush(bike);
            rideRepository.saveAndFlush(ride);
        } catch (OptimisticLockingFailureException e) {
            throw new BusinessRuleViolationException(Bike.NOT_AVAILABLE);
        } catch (DataIntegrityViolationException e) {
            String cause = NestedExceptionUtils.getMostSpecificCause(e).getMessage();
            if (cause != null && cause.contains(ACTIVE_USER_INDEX)) {
                throw new BusinessRuleViolationException(ReservationService.ACTIVE_RESERVATION);
            }
            if (cause != null && cause.contains(ACTIVE_BIKE_INDEX)) {
                throw new BusinessRuleViolationException(Bike.NOT_AVAILABLE);
            }
            throw e;
        }
    }

    /**
     * Ends the caller's ride by docking its bike at a terminal with a free dock (SCRUM-47, BR-05). The bike is
     * AVAILABLE there again, and the ride's overtime is published with {@link RideEnded}, for the overtime fine of
     * the payments module (BR-19), in the same transaction.
     */
    @Transactional
    public RideResponse end(String email, String rideId, EndRideRequest request) {
        AppUser user = userRepository.findByEmail(email)
            .orElseThrow(() -> new ResourceNotFoundException("user not found"));
        Ride ride = rideRepository.findById(rideId).orElseThrow(() -> new ResourceNotFoundException("ride not found"));
        if (!ride.getUserId().equals(user.getId())) {
            throw new RideAccessDeniedException();
        }
        if (ride.getStatus() != RideStatus.IN_PROGRESS) {
            throw new BusinessRuleViolationException(Ride.ALREADY_ENDED);
        }
        Terminal terminal = terminalService.dockingTerminal(request.terminalId(), user.getEmail());
        Instant now = clock.instant();
        Bike bike = ride.getBike();
        bike.dock(terminal);
        ride.end(terminal, now);
        try {
            bikeRepository.saveAndFlush(bike);
        } catch (OptimisticLockingFailureException e) {
            // The same ride was ended by a concurrent request.
            throw new BusinessRuleViolationException(Ride.ALREADY_ENDED);
        }
        rideRepository.saveAndFlush(ride);
        events.publishEvent(new RideEnded(ride.getId(), ride.getUserId(), ride.getOvertimeMinutes(), now));
        return RideResponse.of(ride);
    }

    /** The caller's rides, the latest first. */
    @Transactional(readOnly = true)
    public List<RideResponse> list(String email) {
        AppUser user = userRepository.findByEmail(email)
            .orElseThrow(() -> new ResourceNotFoundException("user not found"));
        return rideRepository.findByUserIdWithBike(user.getId()).stream().map(RideResponse::of).toList();
    }
}
