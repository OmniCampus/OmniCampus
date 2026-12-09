package pt.ua.tqs.omnicampus.integration;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pt.ua.tqs.omnicampus.integration.ApiFixture.inMinutes;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** Unpaid fines (SCRUM-62): BR-23 refuses the operations that start now, and never interrupts one already running. */
class UnpaidFinesIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    private ApiFixture api;

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource({"reserve a bike", "start an immediate ride", "subscribe to a plan", "join the waiting list"})
    @DisplayName("A user with an unpaid fine is refused with \"unpaid fines\" by every operation that starts now (BR-23)")
    void testEveryBlockedOperation(String operation) throws Exception {
        AppUser rider = api.endUser();
        unpaidFineOf(rider);

        blocked(rider, operation)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("unpaid fines"));
    }

    @Test
    @DisplayName("A ride in progress ends normally at a terminal although the user has a fine to pay (BR-23)")
    void testRideInProgressIsNotInterrupted() throws Exception {
        AppUser rider = api.endUser();
        String ride = api.rideOf(rider);
        unpaidFineOf(rider);

        api.endRide(rider, ride, api.terminal(5))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ENDED"))
            .andExpect(jsonPath("$.endedAt").exists());
    }

    @Test
    @DisplayName("Once every fine is paid, the user reserves a bike again (BR-23)")
    void testPayingAllFinesLiftsTheBlock() throws Exception {
        AppUser rider = api.endUser();
        unpaidFineOf(rider);
        String bike = api.availableBike();
        api.reserve(rider, bike, inMinutes(10), inMinutes(70))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("unpaid fines"));

        jdbc.update("UPDATE fines SET status = 'PAID' WHERE user_id = ?", rider.getId());

        api.reserve(rider, bike, inMinutes(10), inMinutes(70))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    /** The request of each blocked operation, aimed at a bike that would be free for any other user. */
    private ResultActions blocked(AppUser rider, String operation) throws Exception {
        return switch (operation) {
            case "reserve a bike" -> api.reserve(rider, api.availableBike(), inMinutes(10), inMinutes(70));
            case "start an immediate ride" -> api.startRide(rider, api.availableBike());
            case "subscribe to a plan" -> {
                api.freePlanBike("E_BIKE");
                yield api.subscribe(rider, "MONTH", "E_BIKE");
            }
            case "join the waiting list" -> {
                api.noFreePlanBike("E_BIKE");
                yield api.subscribe(rider, "MONTH", "E_BIKE");
            }
            default -> throw new IllegalArgumentException("unknown operation " + operation);
        };
    }

    /**
     * A fine still to pay, as a late return leaves one (BR-19). Written directly because paying a fine is SCRUM-61:
     * once it lands, this fixture calls its endpoint instead.
     */
    private void unpaidFineOf(AppUser user) {
        jdbc.update("INSERT INTO fines (id, user_id, type, amount, reason, status, created_at)"
            + " VALUES (?, ?, 'OVERTIME', ?, 'overtime of 30 minutes', 'UNPAID', now())",
            UUID.randomUUID().toString(), user.getId(), new BigDecimal("1.00"));
    }
}
