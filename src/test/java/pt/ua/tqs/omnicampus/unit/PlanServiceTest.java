package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.dto.BikeResponse;
import pt.ua.tqs.omnicampus.payments.application.ChargeOutcome;
import pt.ua.tqs.omnicampus.payments.application.FineService;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts.ChargeStep;
import pt.ua.tqs.omnicampus.payments.application.PaymentService;
import pt.ua.tqs.omnicampus.payments.domain.PaymentGatewayUnavailableException;
import pt.ua.tqs.omnicampus.plans.api.PlanResponse;
import pt.ua.tqs.omnicampus.plans.api.SubscribeRequest;
import pt.ua.tqs.omnicampus.plans.api.SubscriptionResponse;
import pt.ua.tqs.omnicampus.plans.application.ActivePlan;
import pt.ua.tqs.omnicampus.plans.application.PlanCheckout;
import pt.ua.tqs.omnicampus.plans.application.PlanRules;
import pt.ua.tqs.omnicampus.plans.application.PlanService;
import pt.ua.tqs.omnicampus.plans.domain.DepositStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;
import pt.ua.tqs.omnicampus.plans.domain.WaitingListRequest;
import pt.ua.tqs.omnicampus.plans.domain.WaitingStatus;
import pt.ua.tqs.omnicampus.plans.infrastructure.RentalPlanRepository;
import pt.ua.tqs.omnicampus.plans.infrastructure.WaitingListRepository;
import pt.ua.tqs.omnicampus.service.BikeService;
import pt.ua.tqs.omnicampus.service.UserService;

class PlanServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-20T10:00:00Z");
    private static final String EMAIL = "ines@uvs.example";
    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");

    private final RentalPlanRepository plans = mock(RentalPlanRepository.class);
    private final WaitingListRepository waiting = mock(WaitingListRepository.class);
    private final BikeService bikes = mock(BikeService.class);
    private final UserService users = mock(UserService.class);
    private final FineService fines = mock(FineService.class);
    private final PlanCheckout checkout = mock(PlanCheckout.class);
    private final PaymentService payments = mock(PaymentService.class);
    private final PlanRules rules = new PlanRules(CAMPUS, 30, new BigDecimal("15.00"), new BigDecimal("60.00"),
        new BigDecimal("100.00"), new BigDecimal("50.00"), Duration.ofHours(48),
        List.of(LocalDate.parse("2027-02-05")), List.of(LocalDate.parse("2027-07-31")));
    private final PlanService service = new PlanService(plans, waiting, bikes, users, fines, rules, checkout, payments,
        Clock.fixed(NOW, ZoneOffset.UTC));
    private final BikeResponse bike = new BikeResponse("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.PLAN,
        BikeState.RESERVED, "t-1", 80, true, 40.6, -8.6, true, NOW);

    @BeforeEach
    void setUp() {
        when(users.lockedIdOf(EMAIL)).thenReturn("u-1");
        when(plans.save(any(RentalPlan.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(waiting.save(any(WaitingListRequest.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    @DisplayName("With a free plan bike of the type, the plan waits for payment from today with that bike held (BR-14)")
    void testSubscribe() {
        when(bikes.holdFreePlanBike(BikeType.E_BIKE)).thenReturn(Optional.of(bike));

        SubscriptionResponse response = service.subscribe(EMAIL, new SubscribeRequest(PlanType.MONTH, BikeType.E_BIKE));

        assertThat(response.outcome()).isEqualTo(SubscriptionResponse.Outcome.PENDING_PAYMENT);
        PlanResponse plan = response.plan();
        assertThat(plan.status()).isEqualTo(PlanStatus.PENDING_PAYMENT);
        assertThat(plan.startDate()).isEqualTo(LocalDate.parse("2026-11-20"));
        assertThat(plan.endDate()).isEqualTo(LocalDate.parse("2026-12-19"));
        assertThat(plan.price()).isEqualTo(new BigDecimal("15.00"));
        assertThat(plan.depositAmount()).isEqualByComparingTo("50.00");
        assertThat(plan.depositStatus()).isNull();
        assertThat(plan.bikeId()).isEqualTo("b-1");
        assertThat(plan.frameNumber()).isEqualTo("UVS-0042");
        assertThat(response.waitingRequest()).isNull();
        verify(checkout).requireCard("u-1");
    }

    @Test
    @DisplayName("With no free plan bike of the type, the request joins the waiting list after those ahead of it")
    void testWaitingList() {
        when(bikes.holdFreePlanBike(BikeType.CARGO_BIKE)).thenReturn(Optional.empty());
        when(waiting.countAhead(any(), any(), any())).thenReturn(2L);

        SubscriptionResponse response = service.subscribe(EMAIL,
            new SubscribeRequest(PlanType.SEMESTER, BikeType.CARGO_BIKE));

        assertThat(response.outcome()).isEqualTo(SubscriptionResponse.Outcome.WAITING);
        assertThat(response.waitingRequest().status()).isEqualTo(WaitingStatus.WAITING);
        assertThat(response.waitingRequest().bikeType()).isEqualTo(BikeType.CARGO_BIKE);
        assertThat(response.waitingRequest().requestedAt()).isEqualTo(NOW);
        assertThat(response.waitingRequest().position()).isEqualTo(3);
        verify(plans, never()).save(any());
    }

    @Test
    @DisplayName("Subscribing asks the payments module's one unpaid-fine check before any bike is held (BR-23)")
    void testUnpaidFines() {
        doThrow(new BusinessRuleViolationException("unpaid fines")).when(fines).requireNoUnpaidFines("u-1");

        assertThatThrownBy(() -> service.subscribe(EMAIL, new SubscribeRequest(PlanType.MONTH, BikeType.E_BIKE)))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("unpaid fines");
        verify(fines).requireNoUnpaidFines("u-1");
        verify(bikes, never()).holdFreePlanBike(any());
        verify(waiting, never()).save(any());
    }

    @Test
    @DisplayName("A user's requests show the position of the one still waiting")
    void testOwnRequests() {
        WaitingListRequest request = WaitingListRequest.join("w-1", "u-1", PlanType.YEAR, BikeType.E_BIKE, NOW);
        when(users.idOf(EMAIL)).thenReturn("u-1");
        when(waiting.findByUserIdOrderByRequestedAtDesc("u-1")).thenReturn(List.of(request));
        when(waiting.countAhead(BikeType.E_BIKE, NOW, "w-1")).thenReturn(0L);

        assertThat(service.listOwnRequests(EMAIL)).singleElement()
            .satisfies(r -> assertThat(r.position()).isEqualTo(1))
            .satisfies(r -> assertThat(r.planType()).isEqualTo(PlanType.YEAR));
    }

    @Test
    @DisplayName("A user with an active plan or a waiting request cannot ask for another plan (BR-12)")
    void testOnePlanPerUser() {
        when(plans.existsByUserIdAndStatusIn("u-1", Set.of(PlanStatus.PENDING_PAYMENT, PlanStatus.ACTIVE)))
            .thenReturn(true);
        SubscribeRequest request = new SubscribeRequest(PlanType.MONTH, BikeType.E_BIKE);

        assertThatThrownBy(() -> service.subscribe(EMAIL, request))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("user already has an active plan or waiting request");

        when(plans.existsByUserIdAndStatusIn("u-1", Set.of(PlanStatus.PENDING_PAYMENT, PlanStatus.ACTIVE)))
            .thenReturn(false);
        when(waiting.existsByUserIdAndStatusIn(any(), any())).thenReturn(true);
        assertThatThrownBy(() -> service.subscribe(EMAIL, request))
            .hasMessage("user already has an active plan or waiting request");
        verify(bikes, never()).holdFreePlanBike(any());
    }

    @Test
    @DisplayName("The holder's active plan of a bike ends at the start of the day after its last day, campus time")
    void testActivePlanOf() {
        RentalPlan plan = RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.MONTH, LocalDate.parse("2026-11-20"),
            rules.calendar(), new BigDecimal("15.00"), rules.deposit(), Duration.ofHours(48), NOW);
        when(plans.findByUserIdAndBikeIdAndStatus("u-1", "b-1", PlanStatus.ACTIVE)).thenReturn(Optional.of(plan));

        assertThat(service.activePlanOf("u-1", "b-1"))
            .contains(new ActivePlan("p-1", LocalDate.parse("2026-12-20").atStartOfDay(CAMPUS).toInstant()));
        assertThat(service.activePlanOf("u-2", "b-1")).isEmpty();
    }

    @Test
    @DisplayName("A user lists their own plans with their bikes")
    void testListOwn() {
        RentalPlan plan = RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.MONTH, LocalDate.parse("2026-11-20"),
            rules.calendar(), new BigDecimal("15.00"), rules.deposit(), Duration.ofHours(48), NOW);
        when(users.idOf(EMAIL)).thenReturn("u-1");
        when(plans.findByUserIdOrderByCreatedAtDesc("u-1")).thenReturn(List.of(plan));
        when(bikes.get("b-1")).thenReturn(bike);

        assertThat(service.listOwn(EMAIL)).singleElement()
            .satisfies(p -> assertThat(p.frameNumber()).isEqualTo("UVS-0042"));
    }

    private RentalPlan paidPlan(String id) {
        RentalPlan plan = RentalPlan.subscribe(id, "u-1", "b-1", PlanType.SEMESTER, LocalDate.parse("2026-11-20"),
            rules.calendar(), new BigDecimal("60.00"), new BigDecimal("50.00"), Duration.ofHours(48), NOW);
        plan.activate();
        return plan;
    }

    @Test
    @DisplayName("Paying the plan activates it with the deposit held (BR-14)")
    void testPayAuthorised() {
        ChargeStep step = new ChargeStep("pay-1", "tok_visa", new BigDecimal("110.00"), "plan-p-1-0", true);
        when(checkout.beginCharge(EMAIL, "p-1")).thenReturn(step);
        when(payments.send(step)).thenReturn(ChargeOutcome.AUTHORISED);
        RentalPlan plan = paidPlan("p-1");
        when(checkout.settleCharge("pay-1", ChargeOutcome.AUTHORISED)).thenReturn(plan);
        when(bikes.get("b-1")).thenReturn(bike);

        PlanResponse paid = service.pay(EMAIL, "p-1");

        assertThat(paid.status()).isEqualTo(PlanStatus.ACTIVE);
        assertThat(paid.depositStatus()).isEqualTo(DepositStatus.HELD);
        assertThat(paid.depositAmount()).isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("A declined charge leaves the plan waiting for payment, and the user is told \"payment declined\"")
    void testPayDeclined() {
        ChargeStep step = new ChargeStep("pay-1", "tok_declined", new BigDecimal("110.00"), "plan-p-1-0", true);
        when(checkout.beginCharge(EMAIL, "p-1")).thenReturn(step);
        when(payments.send(step)).thenReturn(ChargeOutcome.DECLINED);
        when(checkout.settleCharge("pay-1", ChargeOutcome.DECLINED)).thenReturn(
            RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.SEMESTER, LocalDate.parse("2026-11-20"),
                rules.calendar(), new BigDecimal("60.00"), new BigDecimal("50.00"), Duration.ofHours(48), NOW));

        assertThatThrownBy(() -> service.pay(EMAIL, "p-1"))
            .isInstanceOf(BusinessRuleViolationException.class).hasMessage("payment declined");
    }

    @Test
    @DisplayName("When the gateway does not answer, the user is told to try again later (BR-25)")
    void testPayNoAnswer() {
        ChargeStep step = new ChargeStep("pay-1", "tok_timeout_once", new BigDecimal("110.00"), "plan-p-1-0", true);
        when(checkout.beginCharge(EMAIL, "p-1")).thenReturn(step);
        when(payments.send(step)).thenReturn(ChargeOutcome.PENDING);
        when(checkout.settleCharge("pay-1", ChargeOutcome.PENDING)).thenReturn(
            RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.SEMESTER, LocalDate.parse("2026-11-20"),
                rules.calendar(), new BigDecimal("60.00"), new BigDecimal("50.00"), Duration.ofHours(48), NOW));

        assertThatThrownBy(() -> service.pay(EMAIL, "p-1"))
            .isInstanceOf(PaymentGatewayUnavailableException.class)
            .hasMessage("payment gateway did not answer, try again later");
    }

    @Test
    @DisplayName("Closing the plan returns its deposit (BR-14)")
    void testCloseReturnsTheDeposit() {
        ChargeStep refund = new ChargeStep("pay-2", "tok_visa", new BigDecimal("50.00"), "refund-plan-p-1-0", true);
        RentalPlan held = paidPlan("p-1");
        when(checkout.beginRefund(EMAIL, "p-1")).thenReturn(new PlanCheckout.Closing(held, Optional.of(refund)));
        when(payments.refund(refund)).thenReturn(ChargeOutcome.AUTHORISED);
        RentalPlan closed = paidPlan("p-1");
        closed.close();
        closed.refundDeposit();
        when(checkout.settleRefund("pay-2", ChargeOutcome.AUTHORISED)).thenReturn(closed);
        when(bikes.get("b-1")).thenReturn(bike);

        PlanResponse closedPlan = service.close(EMAIL, "p-1");

        assertThat(closedPlan.status()).isEqualTo(PlanStatus.CLOSED);
        assertThat(closedPlan.depositStatus()).isEqualTo(DepositStatus.REFUNDED);
    }

    @Test
    @DisplayName("A refused refund leaves the deposit held, and the user is told the refund was declined")
    void testCloseRefundDeclined() {
        ChargeStep refund = new ChargeStep("pay-2", "tok_declined", new BigDecimal("50.00"), "refund-plan-p-1-0", true);
        RentalPlan held = paidPlan("p-1");
        when(checkout.beginRefund(EMAIL, "p-1")).thenReturn(new PlanCheckout.Closing(held, Optional.of(refund)));
        when(payments.refund(refund)).thenReturn(ChargeOutcome.DECLINED);
        when(checkout.settleRefund("pay-2", ChargeOutcome.DECLINED)).thenReturn(held);

        assertThatThrownBy(() -> service.close(EMAIL, "p-1"))
            .isInstanceOf(BusinessRuleViolationException.class).hasMessage("deposit refund declined");
    }

    @Test
    @DisplayName("A plan without a deposit closes without a refund (boundary)")
    void testCloseWithoutDeposit() {
        RentalPlan plan = RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.MONTH, LocalDate.parse("2026-11-20"),
            rules.calendar(), new BigDecimal("15.00"), BigDecimal.ZERO, Duration.ofHours(48), NOW);
        plan.activate();
        plan.close();
        when(checkout.beginRefund(EMAIL, "p-1")).thenReturn(new PlanCheckout.Closing(plan, Optional.empty()));
        when(bikes.get("b-1")).thenReturn(bike);

        assertThat(service.close(EMAIL, "p-1").status()).isEqualTo(PlanStatus.CLOSED);
        verify(payments, never()).refund(any());
    }
}
