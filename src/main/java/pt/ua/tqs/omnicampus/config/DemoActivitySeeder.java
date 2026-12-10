package pt.ua.tqs.omnicampus.config;

import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.maintenance.api.AssignTicketRequest;
import pt.ua.tqs.omnicampus.maintenance.api.OpenTicketRequest;
import pt.ua.tqs.omnicampus.maintenance.application.TicketService;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;
import pt.ua.tqs.omnicampus.maintenance.infrastructure.TicketRepository;
import pt.ua.tqs.omnicampus.payments.application.PaymentService;
import pt.ua.tqs.omnicampus.plans.api.PlanResponse;
import pt.ua.tqs.omnicampus.plans.api.SubscribeRequest;
import pt.ua.tqs.omnicampus.plans.application.PlanService;
import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.service.UserService;

/**
 * Gives the demo personas some activity when the {@code demo} profile is active (SCRUM-24, representative data):
 * Inês has a monthly plan with an e-bike, paid with a demo card, Tomás waits in the waiting list for an adapted bike,
 * and the technician Bruno has a ticket on his work list. It goes through the services that own each part, so the business rules hold
 * and the data follows the schema as it evolves. Each part is loaded once: a persona that already has a plan, a
 * request or the ticket is left alone, and without the demo accounts (no {@code DEMO_PASSWORD}) nothing is loaded.
 */
@Component
@Profile("demo")
@Order(DemoActivitySeeder.ORDER)
public class DemoActivitySeeder implements ApplicationRunner {

    /** After the fleet and the accounts it uses. */
    static final int ORDER = DemoAccountsSeeder.ORDER + 1;

    public static final String INES = "ines.carvalho@uvs.example";
    public static final String TOMAS = "tomas.ribeiro@uvs.example";
    public static final String BRUNO = "bruno.matias@uvs.example";
    /** The simulated gateway's token of the end users' demo card: it authorises every charge (SCRUM-52). */
    public static final String DEMO_CARD = "tok_demo";
    /** UVS-0011, a short-use e-bike at the Library. */
    public static final String TICKET_BIKE = "demo-0011";

    private static final Logger LOG = LoggerFactory.getLogger(DemoActivitySeeder.class);

    private final AppUserRepository accounts;
    private final UserService users;
    private final PlanService plans;
    private final PaymentService payments;
    private final TicketService tickets;
    private final TicketRepository ticketRepository;

    public DemoActivitySeeder(AppUserRepository accounts, UserService users, PlanService plans,
                              PaymentService payments, TicketService tickets, TicketRepository ticketRepository) {
        this.accounts = accounts;
        this.users = users;
        this.plans = plans;
        this.payments = payments;
        this.tickets = tickets;
        this.ticketRepository = ticketRepository;
    }

    /** Each part in its own transaction: a part that cannot be loaded is logged and never stops the start. */
    @Override
    public void run(ApplicationArguments args) {
        if (!accounts.existsByEmail(INES) || !accounts.existsByEmail(TOMAS) || !accounts.existsByEmail(BRUNO)) {
            LOG.info("no demo accounts: no demo activity loaded");
            return;
        }
        load("Inês's plan", () -> subscribeOnce(INES, BikeType.E_BIKE));
        // No adapted bike is held for plans in the demo fleet, so the request waits (BR-12).
        load("Tomás's waiting-list request", () -> subscribeOnce(TOMAS, BikeType.ADAPTED_BIKE));
        load("Bruno's ticket", this::ticketOnce);
    }

    /**
     * A plan waits for its payment (BR-14), so the persona gets the demo card first and the plan it holds is paid.
     * A plan an earlier start left waiting for its payment is paid now instead of asking for a second one.
     */
    private void subscribeOnce(String email, BikeType type) {
        if (!plans.listOwnRequests(email).isEmpty()) {
            return;
        }
        List<PlanResponse> own = plans.listOwn(email);
        Optional<PlanResponse> unpaid = own.stream().filter(plan -> plan.status() == PlanStatus.PENDING_PAYMENT)
            .findFirst();
        if (own.isEmpty()) {
            payments.registerCard(email, DEMO_CARD);
            unpaid = Optional.ofNullable(plans.subscribe(email, new SubscribeRequest(PlanType.MONTH, type)).plan());
        }
        unpaid.ifPresent(plan -> plans.pay(email, plan.id()));
    }

    private void ticketOnce() {
        if (!ticketRepository.existsByBikeId(TICKET_BIKE)) {
            String ticket = tickets.open(new OpenTicketRequest(TICKET_BIKE, TicketSeverity.NORMAL,
                "The rear brake squeaks when braking downhill")).id();
            tickets.assign(ticket, new AssignTicketRequest(users.idOf(BRUNO)));
        }
    }

    private static void load(String part, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            LOG.warn("demo activity not loaded: {} ({})", part, e.getMessage());
        }
    }
}
