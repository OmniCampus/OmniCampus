package pt.ua.tqs.omnicampus.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** The overtime fine on a short ride started from a reservation (BR-19), against PostgreSQL. */
@Import(TestClockConfig.class)
class OvertimeFineIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MutableClock clock;

    private ApiFixture api;

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    @DisplayName("A short ride started from a reservation is fined on the end of the reserved period (BR-19)")
    void testReservedRideOvertimeFine() throws Exception {
        AppUser rider = api.endUser();
        String bike = api.availableBike();
        // A minute from now, so the reservation may start and the telemetry is fresh when the ride starts (BR-04, BR-06).
        Instant base = clock.instant().truncatedTo(ChronoUnit.MINUTES).plus(Duration.ofMinutes(1));
        Instant reservedEnd = base.plus(Duration.ofMinutes(30));
        clock.set(base.minus(Duration.ofMinutes(1)));
        api.reserve(rider, bike, base, reservedEnd).andExpect(status().isCreated());
        clock.set(base);
        String ride = ApiFixture.id(api.startRide(rider, bike));

        clock.set(reservedEnd.plus(Duration.ofMinutes(20)));
        api.endRide(rider, ride, api.terminal(5))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.overtimeMinutes").value(20));

        mvc.perform(get("/api/fines").header("Authorization", api.bearer(rider)))
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].type").value("OVERTIME"))
            .andExpect(jsonPath("$[0].amount").value(1.00))
            .andExpect(jsonPath("$[0].status").value("UNPAID"))
            .andExpect(jsonPath("$[0].rideId").value(ride));
    }
}
