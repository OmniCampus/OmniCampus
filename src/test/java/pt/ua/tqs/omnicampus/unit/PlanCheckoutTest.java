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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.dto.BikeResponse;
import pt.ua.tqs.omnicampus.payments.application.ChargeOutcome;
import pt.ua.tqs.omnicampus.payments.application.FineService;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts.ChargeStep;
import pt.ua.tqs.omnicampus.payments.domain.DamageSplit;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.Payment;
import pt.ua.tqs.omnicampus.payments.domain.PaymentKind;
import pt.ua.tqs.omnicampus.plans.application.PlanCheckout;
import pt.ua.tqs.omnicampus.plans.application.PlanRules;
import pt.ua.tqs.omnicampus.plans.domain.AcademicCalendar;
import pt.ua.tqs.omnicampus.plans.domain.DepositStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;
import pt.ua.tqs.omnicampus.plans.infrastructure.RentalPlanRepository;
import pt.ua.tqs.omnicampus.service.BikeService;
import pt.ua.tqs.omnicampus.service.UserService;

/** The transactions around the gateway call of a plan (SCRUM-52, BR-14, BR-25). */
class PlanCheckoutTest {

    private static final Instant NOW = Instant.parse("2026-12-07T12:00:00Z");
    private static final String EMAIL = "ines@uvs.example";
    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");
    private static final AcademicCalendar CALENDAR =
        new AcademicCalendar(30, List.of(LocalDate.parse("2027-02-05")), List.of(LocalDate.parse("2027-07-31")));

    private final RentalPlanRepository plans = mock(RentalPlanRepository.class);
    private final PaymentAttempts attempts = mock(PaymentAttempts.class);
    private final BikeService bikes = mock(BikeService.class);
    private final FineService fines = mock(FineService.class);
    private final UserService users = mock(UserService.class);
    private final PlanRules rules = new PlanRules(CAMPUS, 30, new BigDecimal("15.00"), new BigDecimal("60.00"),
        new BigDecimal("100.00"), Duration.ofHours(48),
        List.of(LocalDate.parse("2027-02-05")), List.of(LocalDate.parse("2027-07-31")), Duration.ofHours(48));
    private final PlanCheckout checkout = new PlanCheckout(plans, attempts, bikes, fines, users, rules,
        Clock.fixed(NOW, ZoneOffset.UTC));

    private final BikeResponse bike = new BikeResponse("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.PLAN,
        BikeState.RESERVED, "t-1", 80, true, 40.6, -8.6, true, NOW);

    @BeforeEach
    void setUp() {
        when(users.idOf(EMAIL)).thenReturn("u-1");
        when(bikes.get("b-1")).thenReturn(bike);
        when(plans.save(any(RentalPlan.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));
    }

    /** A plan that started on 2026-11-06 and ended on 2026-12-05: before the test clock, so it has ended. */
    private RentalPlan endedPlan() {
        return RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.MONTH, LocalDate.parse("2026-11-06"), CALENDAR,
            new BigDecimal("15.00"), new BigDecimal("50.00"), Duration.ofHours(48), NOW);
    }

    private static Payment planPayment(String planId, PaymentKind kind) {
        return Payment.forPlan("pay-1", "u-1", planId, new BigDecimal("50.00"), kind, "tok_visa", "refund-plan-p-1-0", NOW);
    }

    @Test
    @DisplayName("The plan is locked and one attempt of its total is prepared for the gateway (BR-14)")
    void testBeginCharge() {
        RentalPlan plan = endedPlan();
        when(plans.findByIdForUpdate("p-1")).thenReturn(Optional.of(plan));
        ChargeStep step = new ChargeStep("pay-1", "tok_visa", new BigDecimal("65.00"), "plan-p-1-0", true);
        when(attempts.beginPlanCharge("p-1", "u-1", new BigDecimal("65.00"))).thenReturn(step);

        assertThat(checkout.beginCharge(EMAIL, "p-1")).isEqualTo(step);
    }

    @Test
    @DisplayName("Another user's plan is refused, and an unknown one is not found")
    void testBeginChargeAccess() {
        when(users.idOf("other@uvs.example")).thenReturn("u-2");
        when(plans.findByIdForUpdate("p-1")).thenReturn(Optional.of(endedPlan()));
        when(plans.findByIdForUpdate("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> checkout.beginCharge("other@uvs.example", "p-1"))
            .hasMessage("cannot access another user's plan");
        assertThatThrownBy(() -> checkout.beginCharge(EMAIL, "nope"))
            .isInstanceOf(ResourceNotFoundException.class).hasMessage("plan not found");
        verify(attempts, never()).beginPlanCharge(any(), any(), any());
    }

    @Test
    @DisplayName("A plan that is already paid is not charged again")
    void testBeginChargePaid() {
        RentalPlan plan = endedPlan();
        plan.activate();
        when(plans.findByIdForUpdate("p-1")).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> checkout.beginCharge(EMAIL, "p-1"))
            .isInstanceOf(BusinessRuleViolationException.class).hasMessage("plan is not awaiting payment");
    }

    @Test
    @DisplayName("A plan past its payment deadline is not charged: it expires and frees its bike (BR-14)")
    void testBeginChargeOverdue() {
        RentalPlan overdue = RentalPlan.subscribe("p-2", "u-1", "b-2", PlanType.MONTH,
            LocalDate.parse("2026-11-06"), CALENDAR, new BigDecimal("15.00"), new BigDecimal("50.00"),
            Duration.ZERO, NOW);
        when(plans.findByIdForUpdate("p-2")).thenReturn(Optional.of(overdue));

        assertThatThrownBy(() -> checkout.beginCharge(EMAIL, "p-2"))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("plan is not awaiting payment");

        assertThat(overdue.getStatus()).isEqualTo(PlanStatus.EXPIRED);
        verify(bikes).releaseFromPlan("b-2");
        verify(attempts, never()).beginPlanCharge(any(), any(), any());
    }

    @Test
    @DisplayName("An authorised charge activates the plan with its deposit held; a decline leaves it unpaid")
    void testSettleCharge() {
        RentalPlan plan = endedPlan();
        when(plans.findByIdForUpdate("p-1")).thenReturn(Optional.of(plan));
        when(attempts.settlePlan("pay-1", ChargeOutcome.AUTHORISED)).thenReturn(planPayment("p-1", PaymentKind.CHARGE));

        assertThat(checkout.settleCharge("pay-1", ChargeOutcome.AUTHORISED).getStatus())
            .isEqualTo(PlanStatus.ACTIVE);
        assertThat(plan.getDepositStatus()).isEqualTo(DepositStatus.HELD);

        RentalPlan declined = RentalPlan.subscribe("p-2", "u-1", "b-1", PlanType.MONTH,
            LocalDate.parse("2026-11-06"), CALENDAR, new BigDecimal("15.00"), new BigDecimal("50.00"), Duration.ofHours(48), NOW);
        when(plans.findByIdForUpdate("p-2")).thenReturn(Optional.of(declined));
        when(attempts.settlePlan("pay-2", ChargeOutcome.DECLINED)).thenReturn(planPayment("p-2", PaymentKind.CHARGE));

        assertThat(checkout.settleCharge("pay-2", ChargeOutcome.DECLINED).getStatus())
            .isEqualTo(PlanStatus.PENDING_PAYMENT);
        assertThat(declined.getDepositStatus()).isNull();
    }

    @Test
    @DisplayName("A plan ended early is closed with its deposit held for the inspection; none of its price goes back")
    void testCloseBeforeTheEnd() {
        RentalPlan plan = activeSemesterPlan();
        when(plans.findByIdForUpdate("p-1")).thenReturn(Optional.of(plan));

        RentalPlan closed = checkout.closeReturned(EMAIL, "p-1");

        assertThat(closed.getStatus()).isEqualTo(PlanStatus.CLOSED);
        assertThat(closed.getDepositStatus()).isEqualTo(DepositStatus.HELD);
        verify(attempts, never()).beginPlanRefund(any(), any(), any());
        // The returned bike waits for the operator's inspection (SCRUM-53, SCRUM-60).
        verify(bikes).returnFromPlan("b-1");
    }

    /** The plan closed and waiting for the inspection of its bike (SCRUM-60). */
    private RentalPlan closedAwaitingInspection() {
        RentalPlan plan = activeSemesterPlan();
        plan.close();
        when(plans.findReturnToInspect("b-1")).thenReturn(Optional.of(plan));
        return plan;
    }

    private ChargeStep refundOf(String amount) {
        ChargeStep refund = new ChargeStep("pay-1", "tok_visa", new BigDecimal(amount), "refund-plan-p-1-0", true);
        when(attempts.beginPlanRefund("p-1", "u-1", new BigDecimal(amount))).thenReturn(refund);
        return refund;
    }

    @Test
    @DisplayName("Without damage the inspection refunds the deposit left after the late-return fine (BR-20, BR-22)")
    void testInspectionWithoutDamage() {
        closedAwaitingInspection();
        when(fines.lateReturnTakenFrom("p-1")).thenReturn(new BigDecimal("10.00"));
        ChargeStep refund = refundOf("40.00");

        PlanCheckout.Inspection inspection = checkout.beginInspection("b-1", List.of()).orElseThrow();

        assertThat(inspection.refund()).contains(refund);
        assertThat(inspection.plan().getDepositRefund()).isEqualByComparingTo("40.00");
        // The bike can be activated again.
        verify(bikes).inspected("b-1");
        verify(fines, never()).recordDamage(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("A damage is taken from the deposit first, and what is left of it is refunded (BR-22)")
    void testInspectionDamageFromDeposit() {
        closedAwaitingInspection();
        when(fines.lateReturnTakenFrom("p-1")).thenReturn(BigDecimal.ZERO);
        ChargeStep refund = refundOf("25.00");

        PlanCheckout.Inspection inspection = checkout
            .beginInspection("b-1", List.of(new PlanCheckout.Damage("BRAKES", new BigDecimal("25.00")))).orElseThrow();

        assertThat(inspection.refund()).contains(refund);
        verify(fines).recordDamage("u-1", null, "p-1", "BRAKES",
            new DamageSplit(new BigDecimal("25.00"), new BigDecimal("0.00")));
    }

    @Test
    @DisplayName("A damage above the deposit takes all of it and the rest is charged; nothing is refunded (BR-22)")
    void testInspectionDamageAboveDeposit() {
        RentalPlan plan = closedAwaitingInspection();
        when(fines.lateReturnTakenFrom("p-1")).thenReturn(BigDecimal.ZERO);

        PlanCheckout.Inspection inspection = checkout
            .beginInspection("b-1", List.of(new PlanCheckout.Damage("FRAME", new BigDecimal("120.00")))).orElseThrow();

        assertThat(inspection.refund()).isEmpty();
        assertThat(plan.getDepositStatus()).isEqualTo(DepositStatus.FORFEITED);
        verify(fines).recordDamage("u-1", null, "p-1", "FRAME",
            new DamageSplit(new BigDecimal("50.00"), new BigDecimal("70.00")));
        verify(attempts, never()).beginPlanRefund(any(), any(), any());
    }

    @Test
    @DisplayName("A plan with no deposit charges the damage in full, and there is nothing to refund (BR-22)")
    void testInspectionWithoutDeposit() {
        RentalPlan plan = RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.SEMESTER, LocalDate.parse("2026-11-20"),
            CALENDAR, new BigDecimal("60.00"), new BigDecimal("0.00"), Duration.ofHours(48), NOW);
        plan.activate();
        plan.close();
        when(plans.findReturnToInspect("b-1")).thenReturn(Optional.of(plan));

        PlanCheckout.Inspection inspection = checkout
            .beginInspection("b-1", List.of(new PlanCheckout.Damage("BRAKES", new BigDecimal("25.00")))).orElseThrow();

        assertThat(inspection.refund()).isEmpty();
        assertThat(plan.getDepositStatus()).isNull();
        assertThat(plan.awaitsInspection()).isFalse();
        verify(fines).recordDamage("u-1", null, "p-1", "BRAKES",
            DamageSplit.of(new BigDecimal("25.00"), BigDecimal.ZERO));
        verify(attempts, never()).beginPlanRefund(any(), any(), any());
    }

    @Test
    @DisplayName("New damage on a return already inspected is refused, not lost, while its refund is retried")
    void testInspectionRetryWithDamage() {
        RentalPlan plan = closedAwaitingInspection();
        plan.inspect(NOW, new BigDecimal("25.00"));
        List<PlanCheckout.Damage> damage = List.of(new PlanCheckout.Damage("WHEEL", new BigDecimal("40.00")));

        assertThatThrownBy(() -> checkout.beginInspection("b-1", damage))
            .isInstanceOf(BusinessRuleViolationException.class).hasMessage("the return was already inspected");
        verify(fines, never()).recordDamage(any(), any(), any(), any(), any());
        verify(attempts, never()).beginPlanRefund(any(), any(), any());
    }

    @Test
    @DisplayName("Inspecting again after a declined refund retries the refund and does not fine twice")
    void testInspectionRetriesRefund() {
        RentalPlan plan = closedAwaitingInspection();
        plan.inspect(NOW, new BigDecimal("25.00"));
        ChargeStep refund = refundOf("25.00");

        PlanCheckout.Inspection inspection = checkout.beginInspection("b-1", List.of()).orElseThrow();

        assertThat(inspection.refund()).contains(refund);
        verify(fines, never()).recordDamage(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("A bike with no closed plan waiting for its inspection is not a plan return")
    void testNoPlanToInspect() {
        when(plans.findReturnToInspect("b-9")).thenReturn(Optional.empty());

        assertThat(checkout.beginInspection("b-9", List.of())).isEmpty();
    }

    /** A SEMESTER plan from 2026-11-20 to 2027-02-05, paid: the test clock (2026-12-07) is well before its end. */
    private RentalPlan activeSemesterPlan() {
        RentalPlan plan = RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.SEMESTER, LocalDate.parse("2026-11-20"),
            CALENDAR, new BigDecimal("60.00"), new BigDecimal("50.00"), Duration.ofHours(48), NOW);
        plan.activate();
        return plan;
    }

    /** A MONTH plan of 30 days from 2026-11-10, paid: it ends on 2026-12-09, so the test clock is in its last 7 days. */
    private RentalPlan planInItsLastDays() {
        RentalPlan plan = RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.MONTH, LocalDate.parse("2026-11-10"),
            CALENDAR, new BigDecimal("15.00"), new BigDecimal("50.00"), Duration.ofHours(48), NOW);
        plan.activate();
        return plan;
    }

    @Test
    @DisplayName("A renewal in the last 7 days is one attempt of the new price, under a renewal key (BR-15)")
    void testBeginRenewal() {
        RentalPlan plan = planInItsLastDays();
        when(plans.findByIdForUpdate("p-1")).thenReturn(Optional.of(plan));
        ChargeStep step = new ChargeStep("pay-3", "tok_visa", new BigDecimal("15.00"), "renewal-plan-p-1-0", true);
        when(attempts.beginPlanRenewal("p-1", "u-1", new BigDecimal("15.00"))).thenReturn(step);

        assertThat(checkout.beginRenewal(EMAIL, "p-1", new BigDecimal("15.00"), 7)).isEqualTo(step);
    }

    @Test
    @DisplayName("A plan with more than 7 days left is not renewed, and nothing is charged (BR-15)")
    void testRenewalTooEarly() {
        when(plans.findByIdForUpdate("p-1")).thenReturn(Optional.of(activeSemesterPlan()));

        assertThatThrownBy(() -> checkout.beginRenewal(EMAIL, "p-1", new BigDecimal("60.00"), 7))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("plan can be renewed only in its last 7 days");
        verify(attempts, never()).beginPlanRenewal(any(), any(), any());
    }

    @Test
    @DisplayName("A user with an unpaid fine does not renew a plan (BR-23)")
    void testRenewalWithUnpaidFine() {
        when(plans.findByIdForUpdate("p-1")).thenReturn(Optional.of(planInItsLastDays()));
        doThrow(new BusinessRuleViolationException("unpaid fines")).when(fines).requireNoUnpaidFines("u-1");

        assertThatThrownBy(() -> checkout.beginRenewal(EMAIL, "p-1", new BigDecimal("15.00"), 7))
            .isInstanceOf(BusinessRuleViolationException.class).hasMessage("unpaid fines");
        verify(attempts, never()).beginPlanRenewal(any(), any(), any());
    }

    @Test
    @DisplayName("An authorised renewal moves the end and the price; a decline or a repeated answer changes nothing")
    void testSettleRenewal() {
        RentalPlan plan = planInItsLastDays();
        LocalDate end = plan.getEndDate();
        LocalDate renewedEnd = end.plusDays(30);
        when(plans.findByIdForUpdate("p-1")).thenReturn(Optional.of(plan));
        Payment renewal = Payment.forPlan("pay-3", "u-1", "p-1", new BigDecimal("15.00"), PaymentKind.RENEWAL,
            "tok_visa", "renewal-plan-p-1-0", NOW);
        when(attempts.settlePlan("pay-3", ChargeOutcome.DECLINED)).thenReturn(renewal);
        when(attempts.settlePlan("pay-3", ChargeOutcome.AUTHORISED)).thenReturn(renewal);

        assertThat(checkout.settleRenewal("pay-3", ChargeOutcome.DECLINED, renewedEnd).getEndDate()).isEqualTo(end);

        RentalPlan renewed = checkout.settleRenewal("pay-3", ChargeOutcome.AUTHORISED, renewedEnd);
        assertThat(renewed.getEndDate()).isEqualTo(renewedEnd);
        assertThat(renewed.getPrice()).isEqualByComparingTo("15.00");
        assertThat(renewed.getStatus()).isEqualTo(PlanStatus.ACTIVE);

        // The same answer settled again (a concurrent confirmation) does not add a second period.
        assertThat(checkout.settleRenewal("pay-3", ChargeOutcome.AUTHORISED, renewedEnd).getEndDate())
            .isEqualTo(renewedEnd);
    }

    @Test
    @DisplayName("A plan whose bike was not returned is not closed")
    void testCloseBikeInUse() {
        RentalPlan plan = endedPlan();
        plan.activate();
        when(plans.findByIdForUpdate("p-1")).thenReturn(Optional.of(plan));
        when(bikes.get("b-1")).thenReturn(new BikeResponse("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.PLAN,
            BikeState.IN_USE, "t-1", 80, true, 40.6, -8.6, true, NOW));

        assertThatThrownBy(() -> checkout.closeReturned(EMAIL, "p-1"))
            .isInstanceOf(BusinessRuleViolationException.class).hasMessage("bike was not returned");
    }

    @Test
    @DisplayName("A plan with an unpaid fine that is not a late return is not closed, so the fine is not lost (BR-23)")
    void testCloseWithUnpaidFine() {
        RentalPlan plan = endedPlan();
        plan.activate();
        when(plans.findByIdForUpdate("p-1")).thenReturn(Optional.of(plan));
        when(fines.hasOtherUnpaidFines("u-1")).thenReturn(true);

        assertThatThrownBy(() -> checkout.closeReturned(EMAIL, "p-1"))
            .isInstanceOf(BusinessRuleViolationException.class).hasMessage("unpaid fines");
    }

    @Test
    @DisplayName("A 10.00 EUR late-return fine is taken from the 50.00 EUR deposit at the close, never charged (BR-20)")
    void testLateReturnTakenFromDeposit() {
        RentalPlan plan = endedPlan();
        plan.activate();
        Fine fine = mock(Fine.class);
        when(fine.getAmount()).thenReturn(new BigDecimal("10.00"));
        when(plans.findByIdForUpdate("p-1")).thenReturn(Optional.of(plan));
        when(fines.unpaidLateReturns("u-1")).thenReturn(List.of(fine));

        RentalPlan closed = checkout.closeReturned(EMAIL, "p-1");

        verify(fine).markPaid();
        assertThat(closed.getDepositStatus()).isEqualTo(DepositStatus.HELD);
    }

    @Test
    @DisplayName("A deposit fully taken by a late-return fine is forfeited and nothing is sent to the gateway (BR-20)")
    void testDepositFullyTaken() {
        RentalPlan plan = endedPlan();
        plan.activate();
        Fine fine = mock(Fine.class);
        when(fine.getAmount()).thenReturn(new BigDecimal("50.00"));
        when(plans.findByIdForUpdate("p-1")).thenReturn(Optional.of(plan));
        when(fines.unpaidLateReturns("u-1")).thenReturn(List.of(fine));

        RentalPlan closed = checkout.closeReturned(EMAIL, "p-1");

        verify(attempts, never()).beginPlanRefund(any(), any(), any());
        verify(fine).markPaid();
        assertThat(closed.getStatus()).isEqualTo(PlanStatus.CLOSED);
        assertThat(closed.getDepositStatus()).isEqualTo(DepositStatus.FORFEITED);
        // The returned bike waits for the operator's inspection (SCRUM-53).
        verify(bikes).returnFromPlan("b-1");
    }

    @Test
    @DisplayName("An authorised refund after the inspection returns the deposit once; a decline keeps it held")
    void testSettleRefund() {
        RentalPlan plan = endedPlan();
        plan.activate();
        plan.close();
        plan.inspect(NOW, new BigDecimal("40.00"));
        when(plans.findByIdForUpdate("p-1")).thenReturn(Optional.of(plan));
        when(attempts.settlePlan("pay-1", ChargeOutcome.DECLINED)).thenReturn(planPayment("p-1", PaymentKind.REFUND));
        when(attempts.settlePlan("pay-1", ChargeOutcome.AUTHORISED)).thenReturn(planPayment("p-1", PaymentKind.REFUND));

        assertThat(checkout.settleRefund("pay-1", ChargeOutcome.DECLINED).getDepositStatus())
            .isEqualTo(DepositStatus.HELD);
        RentalPlan refunded = checkout.settleRefund("pay-1", ChargeOutcome.AUTHORISED);

        assertThat(refunded.getStatus()).isEqualTo(PlanStatus.CLOSED);
        assertThat(refunded.getDepositStatus()).isEqualTo(DepositStatus.REFUNDED);
        // The same answer settled again (a concurrent confirmation) does not refund twice.
        assertThat(checkout.settleRefund("pay-1", ChargeOutcome.AUTHORISED).getDepositStatus())
            .isEqualTo(DepositStatus.REFUNDED);
    }

    @Test
    @DisplayName("An unpaid plan past its deadline expires and frees its bike; one still in time does not (BR-14)")
    void testExpireUnpaid() {
        RentalPlan overdue = RentalPlan.subscribe("p-2", "u-1", "b-2", PlanType.MONTH, LocalDate.parse("2026-11-06"),
            CALENDAR, new BigDecimal("15.00"), new BigDecimal("50.00"), Duration.ZERO, NOW);
        when(plans.findByIdForUpdate("p-2")).thenReturn(Optional.of(overdue));

        assertThat(checkout.expireUnpaid("p-2")).isTrue();
        assertThat(overdue.getStatus()).isEqualTo(PlanStatus.EXPIRED);
        verify(bikes).releaseFromPlan("b-2");

        RentalPlan inTime = endedPlan();
        when(plans.findByIdForUpdate("p-1")).thenReturn(Optional.of(inTime));
        assertThat(checkout.expireUnpaid("p-1")).isFalse();
        assertThat(inTime.getStatus()).isEqualTo(PlanStatus.PENDING_PAYMENT);
    }

    @Test
    @DisplayName("An ended plan whose bike was returned is closed, its deposit held until the inspection (BR-14)")
    void testCloseEnded() {
        RentalPlan plan = endedPlan();
        plan.activate();
        when(plans.findByIdForUpdate("p-1")).thenReturn(Optional.of(plan));

        RentalPlan closed = checkout.closeReturned(EMAIL, "p-1");

        assertThat(closed.getStatus()).isEqualTo(PlanStatus.CLOSED);
        assertThat(closed.awaitsInspection()).isTrue();
        verify(bikes).returnFromPlan("b-1");
    }

    @Test
    @DisplayName("A plan cannot be paid without a registered card")
    void testRequireCard() {
        when(attempts.hasCard("u-1")).thenReturn(false);

        assertThatThrownBy(() -> checkout.requireCard("u-1"))
            .isInstanceOf(BusinessRuleViolationException.class).hasMessage("no payment card registered");
    }

    @Test
    @DisplayName("The same authorised answer twice activates the plan once, so a duplicate confirmation is harmless")
    void testSettleChargeTwice() {
        RentalPlan plan = endedPlan();
        plan.activate();
        when(plans.findByIdForUpdate("p-1")).thenReturn(Optional.of(plan));
        when(attempts.settlePlan("pay-1", ChargeOutcome.AUTHORISED)).thenReturn(planPayment("p-1", PaymentKind.CHARGE));

        assertThat(checkout.settleCharge("pay-1", ChargeOutcome.AUTHORISED).getStatus())
            .isEqualTo(PlanStatus.ACTIVE);
        assertThat(plan.getDepositStatus()).isEqualTo(DepositStatus.HELD);
    }
}
