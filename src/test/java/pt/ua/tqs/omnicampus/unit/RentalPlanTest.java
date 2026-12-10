package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.plans.domain.AcademicCalendar;
import pt.ua.tqs.omnicampus.plans.domain.DepositStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;

/** The plan price and its refundable deposit: paid before the plan is active, returned when it closes (BR-14). */
class RentalPlanTest {

    private static final Instant NOW = Instant.parse("2026-11-20T10:00:00Z");
    private static final AcademicCalendar CALENDAR = new AcademicCalendar(30, List.of(LocalDate.parse("2027-02-05")),
        List.of(LocalDate.parse("2027-07-31")));

    private static RentalPlan plan(BigDecimal price, BigDecimal deposit) {
        return RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.SEMESTER, LocalDate.parse("2026-11-20"), CALENDAR,
            price, deposit, Duration.ofHours(48), NOW);
    }

    @Test
    @DisplayName("The plan is PENDING_PAYMENT with no deposit held until it is paid (BR-14)")
    void testPendingPayment() {
        RentalPlan plan = plan(new BigDecimal("60.00"), new BigDecimal("50.00"));

        assertThat(plan.getStatus()).isEqualTo(PlanStatus.PENDING_PAYMENT);
        assertThat(plan.getDepositAmount()).isEqualByComparingTo("50.00");
        assertThat(plan.getDepositStatus()).isNull();
        assertThat(plan.total()).isEqualByComparingTo("110.00");
    }

    @Test
    @DisplayName("Paying one amount of price and deposit activates the plan and holds the deposit (BR-14)")
    void testActivate() {
        RentalPlan plan = plan(new BigDecimal("60.00"), new BigDecimal("50.00"));

        plan.activate();

        assertThat(plan.getStatus()).isEqualTo(PlanStatus.ACTIVE);
        assertThat(plan.getDepositStatus()).isEqualTo(DepositStatus.HELD);
    }

    @Test
    @DisplayName("A plan without a deposit becomes active without one (boundary)")
    void testNoDeposit() {
        RentalPlan plan = plan(new BigDecimal("60.00"), BigDecimal.ZERO);

        plan.activate();

        assertThat(plan.getStatus()).isEqualTo(PlanStatus.ACTIVE);
        assertThat(plan.getDepositStatus()).isNull();
        assertThat(plan.total()).isEqualByComparingTo("60.00");
    }

    @Test
    @DisplayName("A plan is activated only once, so its deposit is held only once")
    void testActivateTwice() {
        RentalPlan plan = plan(new BigDecimal("60.00"), new BigDecimal("50.00"));
        plan.activate();

        assertThatThrownBy(plan::activate).isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("plan is not awaiting payment");
    }

    @Test
    @DisplayName("A plan has ended on the first campus day after its last day, not on its last day (BR-14)")
    void testHasEnded() {
        RentalPlan plan = plan(new BigDecimal("60.00"), new BigDecimal("50.00"));

        assertThat(plan.hasEnded(LocalDate.parse("2027-02-05"))).isFalse();
        assertThat(plan.hasEnded(LocalDate.parse("2027-02-06"))).isTrue();
    }

    @Test
    @DisplayName("Closing an ended plan returns its held deposit once (BR-14)")
    void testCloseAndRefund() {
        RentalPlan plan = plan(new BigDecimal("60.00"), new BigDecimal("50.00"));
        plan.activate();

        plan.close();
        plan.refundDeposit();

        assertThat(plan.getStatus()).isEqualTo(PlanStatus.CLOSED);
        assertThat(plan.getDepositStatus()).isEqualTo(DepositStatus.REFUNDED);
        assertThatThrownBy(plan::refundDeposit).isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("deposit is not held");
    }

    @ParameterizedTest(name = "{0}: {1}")
    @DisplayName("A plan ending on 2027-02-05 is renewed only in its last 7 days, from 2027-01-30 to its last day (BR-15)")
    @CsvSource({"2027-01-29, false", "2027-01-30, true", "2027-02-05, true", "2027-02-06, false"})
    void testRenewalWindow(LocalDate today, boolean renewable) {
        RentalPlan plan = plan(new BigDecimal("60.00"), new BigDecimal("50.00"));
        plan.activate();

        assertThat(plan.inRenewalWindow(today, 7)).isEqualTo(renewable);
        if (renewable) {
            plan.requireRenewable(today, 7);
        } else {
            assertThatThrownBy(() -> plan.requireRenewable(today, 7)).isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("plan can be renewed only in its last 7 days");
        }
    }

    @ParameterizedTest(name = "{0}: {1}")
    @DisplayName("With the window changed to 3 days, the same plan is renewed only from 2027-02-03 (BR-15, BR-33)")
    @CsvSource({"2027-02-02, false", "2027-02-03, true", "2027-02-05, true"})
    void testChangedRenewalWindow(LocalDate today, boolean renewable) {
        RentalPlan plan = plan(new BigDecimal("60.00"), new BigDecimal("50.00"));
        plan.activate();

        assertThat(plan.inRenewalWindow(today, 3)).isEqualTo(renewable);
        if (!renewable) {
            assertThatThrownBy(() -> plan.requireRenewable(today, 3)).isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("plan can be renewed only in its last 3 days");
        }
    }

    @Test
    @DisplayName("Only an active plan is renewed: one waiting for its payment is not (BR-15)")
    void testRenewNotActive() {
        RentalPlan plan = plan(new BigDecimal("60.00"), new BigDecimal("50.00"));

        assertThatThrownBy(() -> plan.requireRenewable(LocalDate.parse("2027-02-01"), 7))
            .isInstanceOf(BusinessRuleViolationException.class).hasMessage("plan is not active");
    }

    @Test
    @DisplayName("A renewed plan ends on its new last day, at the new price, with the same deposit held (BR-15)")
    void testRenew() {
        RentalPlan plan = plan(new BigDecimal("60.00"), new BigDecimal("50.00"));
        plan.activate();

        plan.renew(LocalDate.parse("2027-07-31"), new BigDecimal("65.00"));

        assertThat(plan.getEndDate()).isEqualTo(LocalDate.parse("2027-07-31"));
        assertThat(plan.getPrice()).isEqualByComparingTo("65.00");
        assertThat(plan.getStatus()).isEqualTo(PlanStatus.ACTIVE);
        assertThat(plan.getDepositStatus()).isEqualTo(DepositStatus.HELD);
        assertThat(plan.hasEnded(LocalDate.parse("2027-02-06"))).isFalse();
    }
}
