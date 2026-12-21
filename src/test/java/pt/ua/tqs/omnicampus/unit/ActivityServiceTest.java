package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.ReservationStatus;
import pt.ua.tqs.omnicampus.domain.RideStatus;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.dto.ActivityResponse;
import pt.ua.tqs.omnicampus.dto.ReservationResponse;
import pt.ua.tqs.omnicampus.dto.RideResponse;
import pt.ua.tqs.omnicampus.payments.api.FineResponse;
import pt.ua.tqs.omnicampus.payments.api.PaymentResponse;
import pt.ua.tqs.omnicampus.payments.application.FineService;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts;
import pt.ua.tqs.omnicampus.payments.domain.FineStatus;
import pt.ua.tqs.omnicampus.payments.domain.FineType;
import pt.ua.tqs.omnicampus.payments.domain.PaymentKind;
import pt.ua.tqs.omnicampus.payments.domain.PaymentStatus;
import pt.ua.tqs.omnicampus.plans.api.PlanResponse;
import pt.ua.tqs.omnicampus.plans.api.WaitingRequestResponse;
import pt.ua.tqs.omnicampus.plans.application.PlanService;
import pt.ua.tqs.omnicampus.plans.domain.DepositStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.plans.domain.WaitingStatus;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;
import pt.ua.tqs.omnicampus.service.ActivityService;
import pt.ua.tqs.omnicampus.service.ReservationService;
import pt.ua.tqs.omnicampus.service.RideService;

/** The end user's dashboard (SCRUM-68), put together from the modules that own each part. */
class ActivityServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-07T13:00:00Z");
    private static final String EMAIL = "ines.carvalho@uvs.example";

    private final ReservationService reservations = mock(ReservationService.class);
    private final RideService rides = mock(RideService.class);
    private final PlanService plans = mock(PlanService.class);
    private final FineService fines = mock(FineService.class);
    private final PaymentAttempts payments = mock(PaymentAttempts.class);
    private final TerminalRepository terminals = mock(TerminalRepository.class);
    private final ActivityService service = new ActivityService(reservations, rides, plans, fines, payments,
        terminals, Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void setUp() {
        when(terminals.findAllById(any())).thenReturn(List.of(
            new Terminal("t-lib", "Library", 12, 40.63, -8.65), new Terminal("t-eng", "Engineering", 12, 40.64, -8.66)));
    }

    private static RideResponse ride(String id, RideStatus status, Instant dueAt, Long duration) {
        boolean ended = status == RideStatus.ENDED;
        return new RideResponse(id, "b-1", "UVS-0001", null, null, "t-lib", dueAt.minus(Duration.ofHours(2)), dueAt,
            status, ended ? dueAt : null, ended ? "t-eng" : null, duration, ended ? 0 : null);
    }

    private static FineResponse fine(String id, String rideId, String amount) {
        return new FineResponse(id, FineType.OVERTIME, new BigDecimal(amount), "overtime of 10 minutes", rideId, null,
            null, FineStatus.UNPAID, NOW.minusSeconds(60), true, true, null);
    }

    @ParameterizedTest(name = "due in {0} s -> {1} minutes left")
    @DisplayName("A ride shows the whole minutes left before overtime, negative once it is overdue")
    @CsvSource({"1500, 25", "1499, 24", "59, 0", "0, 0", "-1, -1", "-59, -1", "-60, -1", "-61, -2", "-300, -5"})
    void testMinutesLeft(long secondsToDue, long minutesLeft) {
        when(rides.list(EMAIL)).thenReturn(List.of(ride("r-1", RideStatus.IN_PROGRESS, NOW.plusSeconds(secondsToDue),
            null)));

        ActivityResponse activity = service.of(EMAIL);

        assertThat(activity.current().kind()).isEqualTo(ActivityResponse.CurrentKind.RIDE);
        assertThat(activity.current().minutesLeft()).isEqualTo(minutesLeft);
        assertThat(activity.current().started()).isTrue();
        assertThat(activity.current().startsInMillis()).isZero();
    }

    @Test
    @DisplayName("Without a ride, the confirmed reservation is the current use, with its period and time left")
    void testReservation() {
        Instant start = NOW.plus(Duration.ofHours(1));
        when(reservations.list(EMAIL, null)).thenReturn(List.of(
            new ReservationResponse("res-1", "b-1", "UVS-0001", "t-lib", start, start.plus(Duration.ofMinutes(90)),
                ReservationStatus.CONFIRMED)));

        ActivityResponse.CurrentUse current = service.of(EMAIL).current();

        assertThat(current.kind()).isEqualTo(ActivityResponse.CurrentKind.RESERVATION);
        assertThat(current.id()).isEqualTo("res-1");
        assertThat(current.start()).isEqualTo(start);
        assertThat(current.end()).isEqualTo(start.plus(Duration.ofMinutes(90)));
        assertThat(current.minutesLeft()).isEqualTo(150);
        assertThat(current.started()).isFalse();
        assertThat(current.startsInMillis()).isEqualTo(Duration.ofHours(1).toMillis());
    }

    @ParameterizedTest(name = "start {0} s from now -> started: {1}")
    @DisplayName("A reservation is marked as started once the server clock reaches its start time")
    @CsvSource({"60, false", "1, false", "0, true", "-1, true", "-60, true"})
    void testReservationStarted(long startAfterSeconds, boolean started) {
        Instant start = NOW.plusSeconds(startAfterSeconds);
        when(reservations.list(EMAIL, null)).thenReturn(List.of(
            new ReservationResponse("res-1", "b-1", "UVS-0001", "t-lib", start, start.plus(Duration.ofMinutes(90)),
                ReservationStatus.CONFIRMED)));

        ActivityResponse.CurrentUse current = service.of(EMAIL).current();
        assertThat(current.started()).isEqualTo(started);
        assertThat(current.startsInMillis()).isEqualTo(started ? 0 : startAfterSeconds * 1000);
    }

    @ParameterizedTest(name = "end {0} s after now -> current: {1}")
    @DisplayName("A confirmed reservation whose period is over is not the current use, so it never looks overdue")
    @CsvSource({"-60, false", "0, false", "1, true"})
    void testReservationOver(long endAfterSeconds, boolean current) {
        Instant end = NOW.plusSeconds(endAfterSeconds);
        when(reservations.list(EMAIL, null)).thenReturn(List.of(
            new ReservationResponse("res-1", "b-1", "UVS-0001", "t-lib", end.minus(Duration.ofMinutes(90)), end,
                ReservationStatus.CONFIRMED)));

        assertThat(service.of(EMAIL).current() != null).isEqualTo(current);
    }

    @Test
    @DisplayName("Past rides carry their terminals by name and the fines given for them")
    void testPastRides() {
        when(rides.list(EMAIL)).thenReturn(List.of(ride("r-1", RideStatus.ENDED, NOW.minusSeconds(600), 130L),
            ride("r-2", RideStatus.ENDED, NOW.minusSeconds(9000), 60L)));
        when(fines.listOwn(EMAIL)).thenReturn(List.of(fine("f-1", "r-1", "0.50")));

        ActivityResponse activity = service.of(EMAIL);

        assertThat(activity.current()).isNull();
        assertThat(activity.pastRides()).extracting(ActivityResponse.PastRide::id).containsExactly("r-1", "r-2");
        ActivityResponse.PastRide late = activity.pastRides().getFirst();
        assertThat(late.fromTerminal()).isEqualTo("Library");
        assertThat(late.toTerminal()).isEqualTo("Engineering");
        assertThat(late.durationMinutes()).isEqualTo(130L);
        assertThat(late.fine()).isEqualByComparingTo("0.50");
        assertThat(activity.pastRides().get(1).fine()).isNull();
        assertThat(activity.money()).singleElement().satisfies(movement -> {
            assertThat(movement.kind()).isEqualTo(ActivityResponse.MoneyKind.FINE);
            assertThat(movement.amount()).isEqualByComparingTo("0.50");
            assertThat(movement.reason()).isEqualTo("overtime of 10 minutes");
            assertThat(movement.status()).isEqualTo("UNPAID");
            assertThat(movement.payable()).isTrue();
        });
    }

    @ParameterizedTest(name = "{0} of {1} -> {2}: {3}")
    @DisplayName("A payment or refund says what it was for, and leaves nothing to pay or contest (US-28)")
    @CsvSource({
        "CHARGE, plan, PAYMENT, price and deposit of the semester plan",
        "RENEWAL, plan, PAYMENT, renewal of the semester plan",
        "REFUND, plan, REFUND, deposit of the semester plan",
        "CHARGE, fine, PAYMENT, fine: overtime of 10 minutes",
        "REFUND, fine, REFUND, fine: overtime of 10 minutes"})
    void testPaymentReason(PaymentKind kind, String of, ActivityResponse.MoneyKind shown, String reason) {
        boolean plan = "plan".equals(of);
        when(plans.listOwn(EMAIL)).thenReturn(List.of(semesterPlan()));
        when(fines.listOwn(EMAIL)).thenReturn(List.of(fine("f-1", null, "0.50")));
        when(payments.listOwn(EMAIL)).thenReturn(List.of(new PaymentResponse("pay-1", kind, new BigDecimal("0.50"),
            plan ? null : "f-1", plan ? "p-1" : null, PaymentStatus.DECLINED, NOW)));

        assertThat(service.of(EMAIL).money()).filteredOn(m -> "pay-1".equals(m.id())).singleElement().satisfies(m -> {
            assertThat(m.kind()).isEqualTo(shown);
            assertThat(m.reason()).isEqualTo(reason);
            assertThat(m.amount()).isEqualByComparingTo("0.50");
            assertThat(m.status()).isEqualTo("DECLINED");
            assertThat(m.payable()).isFalse();
            assertThat(m.contestable()).isFalse();
        });
    }

    @Test
    @DisplayName("Fines, payments and refunds are in one list, the latest first")
    void testMoneyOrder() {
        when(plans.listOwn(EMAIL)).thenReturn(List.of(semesterPlan()));
        when(fines.listOwn(EMAIL)).thenReturn(List.of(fine("f-1", null, "0.50")));
        when(payments.listOwn(EMAIL)).thenReturn(List.of(
            new PaymentResponse("after", PaymentKind.CHARGE, new BigDecimal("0.50"), "f-1", null,
                PaymentStatus.AUTHORISED, NOW.minusSeconds(59)),
            new PaymentResponse("before", PaymentKind.CHARGE, new BigDecimal("110.00"), null, "p-1",
                PaymentStatus.AUTHORISED, NOW.minusSeconds(61))));

        assertThat(service.of(EMAIL).money()).extracting(ActivityResponse.MoneyMovement::id)
            .containsExactly("after", "f-1", "before");
    }

    private static PlanResponse semesterPlan() {
        return new PlanResponse("p-1", PlanType.SEMESTER, "b-9", "UVS-0009", LocalDate.of(2026, 12, 1),
            LocalDate.of(2027, 2, 5), new BigDecimal("60.00"), new BigDecimal("50.00"), DepositStatus.HELD,
            PlanStatus.ACTIVE, false);
    }

    @Test
    @DisplayName("An offered waiting request shows its offered bike and deadline")
    void testOfferedWaitingRequest() {
        WaitingRequestResponse offered = new WaitingRequestResponse("w-2", PlanType.MONTH, BikeType.E_BIKE,
            WaitingStatus.OFFERED, NOW, 3, null, "b-9", NOW.plus(Duration.ofHours(48)));
        when(plans.listOwnRequests(EMAIL)).thenReturn(List.of(offered));

        ActivityResponse activity = service.of(EMAIL);

        assertThat(activity.waitingRequest()).isEqualTo(offered);
        assertThat(activity.waitingRequest().status()).isEqualTo(WaitingStatus.OFFERED);
        assertThat(activity.waitingRequest().offeredBikeId()).isEqualTo("b-9");
        assertThat(activity.waitingRequest().offerExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(48)));
    }

    @Test
    @DisplayName("The active plan shows its end date, and the waiting request its position")
    void testPlanAndWaitingRequest() {
        PlanResponse active = semesterPlan();
        WaitingRequestResponse waiting = new WaitingRequestResponse("w-1", PlanType.MONTH, BikeType.CARGO_BIKE,
            WaitingStatus.WAITING, NOW, 3, 3L, null, null);
        when(plans.listOwn(EMAIL)).thenReturn(List.of(active));
        when(plans.listOwnRequests(EMAIL)).thenReturn(List.of(waiting));

        ActivityResponse activity = service.of(EMAIL);

        assertThat(activity.plan()).isEqualTo(active);
        assertThat(activity.plan().endDate()).isEqualTo(LocalDate.of(2027, 2, 5));
        assertThat(activity.waitingRequest()).isEqualTo(waiting);
        assertThat(activity.waitingRequest().position()).isEqualTo(3L);
    }

    @Test
    @DisplayName("A new user has an empty dashboard")
    void testEmpty() {
        ActivityResponse activity = service.of(EMAIL);

        assertThat(activity.current()).isNull();
        assertThat(activity.plan()).isNull();
        assertThat(activity.waitingRequest()).isNull();
        assertThat(activity.pastRides()).isEmpty();
        assertThat(activity.money()).isEmpty();
    }
}
