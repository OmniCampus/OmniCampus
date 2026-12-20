package pt.ua.tqs.omnicampus.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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
import pt.ua.tqs.omnicampus.payments.api.PaymentResponse;
import pt.ua.tqs.omnicampus.payments.application.FineService;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts;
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
    private final PaymentAttempts payments;
    private final TerminalRepository terminals;
    private final Clock clock;

    public ActivityService(ReservationService reservations, RideService rides, PlanService plans, FineService fines,
                           PaymentAttempts payments, TerminalRepository terminals, Clock clock) {
        this.reservations = reservations;
        this.rides = rides;
        this.plans = plans;
        this.fines = fines;
        this.payments = payments;
        this.terminals = terminals;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ActivityResponse of(String email) {
        Instant now = clock.instant();
        List<RideResponse> myRides = rides.list(email);
        List<FineResponse> myFines = fines.listOwn(email);
        List<PlanResponse> myPlans = plans.listOwn(email);
        PlanResponse plan = myPlans.stream()
            .filter(p -> p.status() == PlanStatus.ACTIVE).findFirst().orElse(null);
        WaitingRequestResponse waiting = plans.listOwnRequests(email).stream()
            .filter(r -> r.status() == WaitingStatus.WAITING || r.status() == WaitingStatus.OFFERED).findFirst()
            .orElse(null);
        return new ActivityResponse(current(email, myRides, now), plan, waiting, pastRides(myRides, myFines),
            money(myFines, payments.listOwn(email), myPlans));
    }

    /** Every fine, payment and refund, the latest first. */
    private static List<MoneyMovement> money(List<FineResponse> myFines, List<PaymentResponse> myPayments,
                                             List<PlanResponse> myPlans) {
        Map<String, String> fineReasons = myFines.stream()
            .collect(Collectors.toMap(FineResponse::id, FineResponse::reason));
        Map<String, String> planNames = myPlans.stream()
            .collect(Collectors.toMap(PlanResponse::id, p -> p.planType().name().toLowerCase(Locale.ROOT) + " plan"));
        return Stream.concat(myFines.stream().map(MoneyMovement::fine),
                myPayments.stream().map(p -> MoneyMovement.payment(p, p.fineId() == null
                    ? planReason(p, planNames.get(p.planId())) : "fine: " + fineReasons.get(p.fineId()))))
            .sorted(Comparator.comparing(MoneyMovement::at).reversed())
            .toList();
    }

    private static String planReason(PaymentResponse payment, String plan) {
        return switch (payment.kind()) {
            case CHARGE -> "price and deposit of the " + plan;
            case RENEWAL -> "renewal of the " + plan;
            case REFUND -> "deposit of the " + plan;
        };
    }

    /**
     * The whole minutes until {@code due}, rounded down (BR-19): zero only at the due second, negative once overdue,
     * so a late use is never mistaken for one due now.
     */
    static long minutesLeft(Instant due, Instant now) {
        return Math.floorDiv(Duration.between(now, due).getSeconds(), 60);
    }

    /** The milliseconds from {@code now} until {@code start}, or zero once the start time has been reached. */
    static long startsInMillis(Instant start, Instant now) {
        return Math.max(0, Duration.between(now, start).toMillis());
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
                r.startedAt(), r.dueAt(), minutesLeft(r.dueAt(), now), true, 0))
            .orElseGet(() -> reservations.list(email, null).stream()
                .filter(r -> r.status() == ReservationStatus.CONFIRMED && r.end().isAfter(now))
                .findFirst()
                .map(r -> new CurrentUse(ActivityResponse.CurrentKind.RESERVATION, r.id(), r.bikeId(),
                    r.frameNumber(), r.start(), r.end(), minutesLeft(r.end(), now), !now.isBefore(r.start()),
                    startsInMillis(r.start(), now)))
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
