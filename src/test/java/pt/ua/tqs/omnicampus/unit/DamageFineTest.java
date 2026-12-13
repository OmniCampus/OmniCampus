package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.InvalidRequestException;
import pt.ua.tqs.omnicampus.payments.application.DamagePriceList;
import pt.ua.tqs.omnicampus.payments.domain.DamageSplit;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.FineStatus;
import pt.ua.tqs.omnicampus.payments.domain.FineType;
import pt.ua.tqs.omnicampus.plans.domain.AcademicCalendar;
import pt.ua.tqs.omnicampus.plans.domain.DepositStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;

/** SCRUM-60, BR-22: damage found at inspection, fined from the price list and taken from the deposit first. */
class DamageFineTest {

    private static final Instant NOW = Instant.parse("2027-02-07T10:00:00Z");
    private static final AcademicCalendar CALENDAR = new AcademicCalendar(30, List.of(LocalDate.parse("2027-02-05")),
        List.of(LocalDate.parse("2027-07-31")));

    private static RentalPlan closedPlan() {
        RentalPlan plan = RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.SEMESTER, LocalDate.parse("2026-11-20"),
            CALENDAR, new BigDecimal("60.00"), new BigDecimal("50.00"), Duration.ofHours(48), NOW);
        plan.activate();
        plan.close();
        return plan;
    }

    @ParameterizedTest(name = "price {0}, deposit left {1} -> {2} from the deposit, {3} charged")
    @DisplayName("The deposit pays the damage first; the rest is charged to the user")
    @CsvSource({
        "25.00, 50.00, 25.00, 0.00",
        "50.00, 50.00, 50.00, 0.00",
        "50.01, 50.00, 50.00, 0.01",
        "120.00, 50.00, 50.00, 70.00",
        "25.00, 0.00, 0.00, 25.00"
    })
    void testSplit(BigDecimal price, BigDecimal left, BigDecimal fromDeposit, BigDecimal rest) {
        DamageSplit split = DamageSplit.of(price, left);

        assertThat(split.fromDeposit()).isEqualByComparingTo(fromDeposit);
        assertThat(split.charged()).isEqualByComparingTo(rest);
    }

    @Test
    @DisplayName("A damage fine taken from the deposit is paid; one charged to the user is unpaid and payable by card")
    void testDamageFines() {
        Fine fromDeposit = Fine.damage("f-1", "u-1", null, "p-1", "BRAKES", new BigDecimal("25.00"), true, NOW);
        Fine charged = Fine.damage("f-2", "u-1", "r-1", null, "WHEEL", new BigDecimal("40.00"), false, NOW);

        assertThat(fromDeposit.getType()).isEqualTo(FineType.DAMAGE);
        assertThat(fromDeposit.getStatus()).isEqualTo(FineStatus.PAID);
        assertThat(fromDeposit.getReason()).isEqualTo("damage: BRAKES, taken from the deposit");
        assertThat(fromDeposit.getPlanId()).isEqualTo("p-1");
        assertThat(charged.getStatus()).isEqualTo(FineStatus.UNPAID);
        assertThat(charged.getReason()).isEqualTo("damage: WHEEL");
        assertThat(charged.getRideId()).isEqualTo("r-1");
        assertThat(charged.isPayableByCard()).isTrue();
    }

    @Test
    @DisplayName("The deposit of a closed plan stays held until the bike is inspected")
    void testDepositHeldUntilInspection() {
        RentalPlan plan = closedPlan();

        assertThat(plan.getDepositStatus()).isEqualTo(DepositStatus.HELD);
        assertThat(plan.awaitsInspection()).isTrue();

        plan.inspect(NOW, new BigDecimal("25.00"));

        assertThat(plan.awaitsInspection()).isFalse();
        assertThat(plan.getDepositRefund()).isEqualByComparingTo("25.00");
        assertThat(plan.getDepositStatus()).isEqualTo(DepositStatus.HELD);
        assertThat(plan.awaitsRefund()).isTrue();
        plan.refundDeposit();
        assertThat(plan.awaitsRefund()).isFalse();
    }

    @Test
    @DisplayName("A deposit fully taken by the damage is forfeited at the inspection, with nothing to refund")
    void testDepositForfeited() {
        RentalPlan plan = closedPlan();

        plan.inspect(NOW, BigDecimal.ZERO);

        assertThat(plan.getDepositStatus()).isEqualTo(DepositStatus.FORFEITED);
        assertThat(plan.awaitsRefund()).isFalse();
    }

    @Test
    @DisplayName("A return is inspected once, and only once the plan is closed")
    void testInspectOnce() {
        RentalPlan plan = closedPlan();
        plan.inspect(NOW, new BigDecimal("50.00"));

        assertThatThrownBy(() -> plan.inspect(NOW, new BigDecimal("50.00")))
            .isInstanceOf(BusinessRuleViolationException.class).hasMessage("the return was already inspected");
    }

    @Test
    @DisplayName("The price list names the damage items; an unknown item is refused")
    void testPriceList() {
        DamagePriceList prices = new DamagePriceList(Map.of("BRAKES", new BigDecimal("25.00")));

        assertThat(prices.priceOf("brakes")).isEqualByComparingTo("25.00");
        assertThatThrownBy(() -> prices.priceOf("SEAT")).isInstanceOf(InvalidRequestException.class)
            .hasMessage("unknown damage item: SEAT");
    }
}
