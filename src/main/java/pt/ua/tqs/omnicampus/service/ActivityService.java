package pt.ua.tqs.omnicampus.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.ReservationStatus;
import pt.ua.tqs.omnicampus.domain.RideStatus;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.dto.ActivityResponse;
import pt.ua.tqs.omnicampus.dto.ActivityResponse.CurrentUse;
import pt.ua.tqs.omnicampus.dto.ActivityResponse.MoneyMovement;
import pt.ua.tqs.omnicampus.dto.ActivityResponse.PastRide;
import pt.ua.tqs.omnicampus.dto.RideResponse;
import pt.ua.tqs.omnicampus.payments.api.FineResponse;
import pt.ua.tqs.omnicampus.payments.application.FineService;
import pt.ua.tqs.omnicampus.payments.domain.FineStatus;
import pt.ua.tqs.omnicampus.plans.api.PlanResponse;
import pt.ua.tqs.omnicampus.plans.api.WaitingRequestResponse;
import pt.ua.tqs.omnicampus.plans.application.PlanService;
import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.WaitingStatus;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;

/**
 * The end user's dashboard (SCRUM-68), put together from the reservations, rides, plans and payments of the caller
 * only (BR-02): each part is read through the service that owns it.
 */
@Service
public class ActivityService {

    /** A fine an accepted contest took back is not a cost of its ride any more (BR-24). */
    private static final Set<FineStatus> GIVEN_UP = EnumSet.of(FineStatus.CANCELLED, FineStatus.REFUNDED);

    private final ReservationService reservations;
    private final RideService rides;
    private final PlanService plans;
    private final FineService fines;
    private final TerminalRepository terminals;
    private final Clock clock;

    public ActivityService(ReservationService reservations, RideService rides, PlanService plans, FineService fines,
                           TerminalRepository terminals, Clock clock) {
        this.reservations = reservations;
        this.rides = rides;
        this.plans = plans;
        this.fines = fines;
        this.terminals = terminals;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ActivityResponse of(String email) {
        Instant now = clock.instant();
        List<RideResponse> myRides = rides.list(email);
        List<FineResponse> myFines = fines.listOwn(email);
        PlanResponse plan = plans.listOwn(email).stream()
            .filter(p -> p.status() == PlanStatus.ACTIVE).findFirst().orElse(null);
        WaitingRequestResponse waiting = plans.listOwnRequests(email).stream()
            .filter(r -> r.status() == WaitingStatus.WAITING || r.status() == WaitingStatus.OFFERED).findFirst()
            .orElse(null);
        List<MoneyMovement> money = myFines.stream().map(MoneyMovement::fine).toList();
        return new ActivityResponse(current(email, myRides, now), plan, waiting, pastRides(myRides, myFines), money);
    }

    /**
     * The whole minutes until {@code due}, rounded down (BR-19): zero only at the due second, negative once overdue,
     * so a late use is never mistaken for one due now.
     */
    static long minutesLeft(Instant due, Instant now) {
        return Math.floorDiv(Duration.between(now, due).getSeconds(), 60);
    }

    /**
     * A ride in progress, or else the confirmed reservation whose period is not over yet; a user has at most one of them
     * (BR-07). A reservation past its end is not in use, so it never shows as an overdue ride.
     */
    private CurrentUse current(String email, List<RideResponse> myRides, Instant now) {
        return myRides.stream()
            .filter(r -> r.status() == RideStatus.IN_PROGRESS)
            .findFirst()
            .map(r -> new CurrentUse(ActivityResponse.CurrentKind.RIDE, r.id(), r.bikeId(), r.frameNumber(),
                r.startedAt(), r.dueAt(), minutesLeft(r.dueAt(), now)))
            .orElseGet(() -> reservations.list(email, null).stream()
                .filter(r -> r.status() == ReservationStatus.CONFIRMED && r.end().isAfter(now))
                .findFirst()
                .map(r -> new CurrentUse(ActivityResponse.CurrentKind.RESERVATION, r.id(), r.bikeId(),
                    r.frameNumber(), r.start(), r.end(), minutesLeft(r.end(), now)))
                .orElse(null));
    }

    private List<PastRide> pastRides(List<RideResponse> myRides, List<FineResponse> myFines) {
        Map<String, BigDecimal> fineByRide = myFines.stream()
            .filter(f -> f.rideId() != null && !GIVEN_UP.contains(f.status()))
            .collect(Collectors.toMap(FineResponse::rideId, FineResponse::amount, BigDecimal::add));
        List<RideResponse> ended = myRides.stream().filter(r -> r.status() == RideStatus.ENDED).toList();
        Set<String> terminalIds = new HashSet<>();
        ended.forEach(r -> {
            terminalIds.add(r.fromTerminalId());
            terminalIds.add(r.toTerminalId());
        });
        terminalIds.remove(null);
        Map<String, String> names = terminals.findAllById(terminalIds).stream()
            .collect(Collectors.toMap(Terminal::getId, Terminal::getName));
        return ended.stream()
            .map(r -> new PastRide(r.id(), r.startedAt(), r.endedAt(), names.get(r.fromTerminalId()),
                names.get(r.toTerminalId()), r.durationMinutes(), r.overtimeMinutes(),
                fineByRide.get(r.id())))
            .toList();
    }
}
