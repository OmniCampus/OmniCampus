package pt.ua.tqs.omnicampus.unit;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.config.DemoActivitySeeder;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.maintenance.application.TicketService;
import pt.ua.tqs.omnicampus.maintenance.infrastructure.TicketRepository;
import pt.ua.tqs.omnicampus.payments.application.PaymentService;
import pt.ua.tqs.omnicampus.plans.api.PlanResponse;
import pt.ua.tqs.omnicampus.plans.api.SubscribeRequest;
import pt.ua.tqs.omnicampus.plans.api.SubscriptionResponse;
import pt.ua.tqs.omnicampus.plans.application.PlanService;
import pt.ua.tqs.omnicampus.plans.domain.DepositStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.service.UserService;

/**
 * Inês's demo plan since plans are paid (SCRUM-52, BR-14): a plan waits for its payment, so the seeder registers a
 * demo card and pays the plan it holds. The payment runs in its own transactions, so it is checked here; the
 * integration test checks the rest against the database.
 */
class DemoActivitySeederTest {

    private static final String INES = DemoActivitySeeder.INES;

    private final AppUserRepository accounts = mock(AppUserRepository.class);
    private final PlanService plans = mock(PlanService.class);
    private final PaymentService payments = mock(PaymentService.class);
    private final TicketRepository ticketRepository = mock(TicketRepository.class);

    private final DemoActivitySeeder seeder = new DemoActivitySeeder(accounts, mock(UserService.class), plans,
        payments, mock(TicketService.class), ticketRepository);

    @BeforeEach
    void setUp() {
        when(accounts.existsByEmail(anyString())).thenReturn(true);
        // Bruno's ticket is already there: these tests are about the plans.
        when(ticketRepository.existsByBikeId(DemoActivitySeeder.TICKET_BIKE)).thenReturn(true);
        when(plans.subscribe(anyString(), any())).thenReturn(SubscriptionResponse.waiting(null));
    }

    private static PlanResponse plan(PlanStatus status) {
        return new PlanResponse("plan-1", PlanType.MONTH, "demo-0016", "UVS-0016", LocalDate.of(2026, 12, 9),
            LocalDate.of(2027, 1, 8), new BigDecimal("15.00"), new BigDecimal("50.00"), DepositStatus.HELD, status, false);
    }

    @Test
    @DisplayName("Ines without a plan gets the demo card, a monthly e-bike plan, and the plan paid")
    void testPlanSubscribedAndPaid() {
        when(plans.subscribe(eq(INES), any()))
            .thenReturn(SubscriptionResponse.pendingPayment(plan(PlanStatus.PENDING_PAYMENT)));

        seeder.run(null);

        verify(payments).registerCard(INES, DemoActivitySeeder.DEMO_CARD);
        verify(plans).subscribe(INES, new SubscribeRequest(PlanType.MONTH, BikeType.E_BIKE));
        verify(plans).pay(INES, "plan-1");
    }

    @Test
    @DisplayName("A plan left waiting for its payment by an earlier start is paid, not subscribed again")
    void testPendingPlanPaid() {
        when(plans.listOwn(INES)).thenReturn(List.of(plan(PlanStatus.PENDING_PAYMENT)));

        seeder.run(null);

        verify(plans, never()).subscribe(eq(INES), any());
        verify(plans).pay(INES, "plan-1");
    }

    @Test
    @DisplayName("An active plan is left as it is")
    void testActivePlanKept() {
        when(plans.listOwn(INES)).thenReturn(List.of(plan(PlanStatus.ACTIVE)));

        seeder.run(null);

        verify(plans, never()).subscribe(eq(INES), any());
        verify(plans, never()).pay(anyString(), anyString());
    }

    @Test
    @DisplayName("Tomas, who joins the waiting list, has nothing to pay")
    void testWaitingRequestNotPaid() {
        seeder.run(null);

        verify(plans).subscribe(DemoActivitySeeder.TOMAS, new SubscribeRequest(PlanType.MONTH, BikeType.ADAPTED_BIKE));
        verify(plans, never()).pay(eq(DemoActivitySeeder.TOMAS), anyString());
    }
}
