package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import javax.sql.DataSource;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.config.DemoAccountsSeeder;
import pt.ua.tqs.omnicampus.config.DemoActivitySeeder;
import pt.ua.tqs.omnicampus.config.DemoFleetSeeder;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.maintenance.application.TicketService;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketStatus;
import pt.ua.tqs.omnicampus.maintenance.infrastructure.TicketRepository;
import pt.ua.tqs.omnicampus.payments.application.PaymentService;
import pt.ua.tqs.omnicampus.plans.application.PlanService;
import pt.ua.tqs.omnicampus.plans.domain.WaitingStatus;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.service.UserService;

/**
 * SCRUM-24: the demo profile also loads activity, through the services that own it, so the personas have something
 * to show: a plan, a waiting-list request and a ticket on a technician's work list (rolled back after each test).
 */
@Transactional
class DemoActivitySeederIT extends AbstractOmniCampusIT {

    private static final String PASSWORD = "demo-password-1";

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private PasswordEncoder encoder;

    @Autowired
    private UserService userService;

    @Autowired
    private PlanService plans;

    @Autowired
    private PaymentService payments;

    @Autowired
    private TicketService tickets;

    @Autowired
    private TicketRepository ticketRepository;

    private DemoActivitySeeder seeder() {
        return new DemoActivitySeeder(users, userService, plans, payments, tickets, ticketRepository);
    }

    @Test
    @DisplayName("Ines has a plan, Tomas waits for an adapted bike and Bruno has a ticket; loading again changes nothing")
    void testActivityLoadedOnce() {
        new DemoFleetSeeder(dataSource).run(null);
        new DemoAccountsSeeder(users, encoder, PASSWORD).run(null);
        // The database is shared by the run: other tests may have left free plan bikes behind.
        jdbc.update("UPDATE bikes SET state = 'MAINTENANCE' WHERE bike_usage = 'PLAN' AND state = 'AVAILABLE'"
            + " AND id NOT LIKE 'demo-%'");

        seeder().run(null);
        seeder().run(null);

        // Her plan holds a demo e-bike for plans. It is paid in transactions of its own (BR-14), which cannot see this
        // test's data, so the payment is checked by DemoActivitySeederTest and on a demo start.
        assertThat(plans.listOwn(DemoActivitySeeder.INES)).singleElement()
            .satisfies(plan -> assertThat(plan.frameNumber()).isIn("UVS-0016", "UVS-0017"));
        assertThat(plans.listOwnRequests(DemoActivitySeeder.TOMAS)).singleElement().satisfies(request -> {
            assertThat(request.status()).isEqualTo(WaitingStatus.WAITING);
            assertThat(request.bikeType()).isEqualTo(BikeType.ADAPTED_BIKE);
            // In the line: other tests may have left requests for the same type in the shared database.
            assertThat(request.position()).isPositive();
        });
        assertThat(tickets.workList(DemoActivitySeeder.BRUNO)).singleElement().satisfies(ticket -> {
            assertThat(ticket.bikeId()).isEqualTo(DemoActivitySeeder.TICKET_BIKE);
            assertThat(ticket.status()).isEqualTo(TicketStatus.ASSIGNED);
        });
        // The ticket took the bike out of service (BR-26).
        assertThat(jdbc.queryForObject("SELECT state FROM bikes WHERE id = ?", String.class,
            DemoActivitySeeder.TICKET_BIKE)).isEqualTo("MAINTENANCE");
    }

    @Test
    @DisplayName("Without the demo accounts (no DEMO_PASSWORD) no activity is loaded and the start does not fail")
    void testNoAccountsNoActivity() {
        assumeFalse(users.existsByEmail(DemoActivitySeeder.INES), "the demo accounts exist in this database");
        new DemoFleetSeeder(dataSource).run(null);

        seeder().run(null);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM maintenance_tickets WHERE bike_id = ?", Long.class,
            DemoActivitySeeder.TICKET_BIKE)).isZero();
    }
}
