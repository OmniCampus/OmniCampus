package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;
import pt.ua.tqs.omnicampus.service.ReservationExpiryJob;

/** The fine for repeated no-shows (SCRUM-59, BR-21) through the API, against PostgreSQL. */
@Import(TestClockConfig.class)
class NoShowFineIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ReservationExpiryJob expiryJob;

    @Autowired
    private MutableClock clock;

    private ApiFixture api;

    /** The clock is shared by the test context: start from the real time, whatever another class left. */
    @BeforeEach
    void realClock() {
        clock.reset();
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private String bearer(String email, Role role) {
        return "Bearer " + tokenProvider.generateToken(email, role);
    }

    private String bearer(AppUser user) {
        return bearer(user.getEmail(), user.getRole());
    }

    private String operator() {
        return bearer("operator@uvs.example", Role.OPERATOR);
    }

    private AppUser user(Role role) {
        String email = unique(role.name()).toLowerCase().replace('_', '.') + "@uvs.example";
        return users.save(new AppUser(UUID.randomUUID().toString(), email, "hash", "Rider", role));
    }

    /** A terminal and a SHORT bike made AVAILABLE with fresh telemetry and a charged battery. */
    private String availableBike() throws Exception {
        String terminal = JsonPath.read(mvc.perform(post("/api/terminals").header("Authorization", operator())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"%s\",\"docks\":10,\"latitude\":40.63,\"longitude\":-8.65}".formatted(unique("T"))))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        String bike = JsonPath.read(mvc.perform(post("/api/bikes").header("Authorization", operator())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"frameNumber\":\"%s\",\"type\":\"E_BIKE\",\"usage\":\"SHORT\",\"terminalId\":\"%s\"}"
                    .formatted(unique("NSF"), terminal)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        jdbc.update("UPDATE bikes SET state = 'AVAILABLE', last_telemetry_at = now(), battery_pct = 80 WHERE id = ?", bike);
        return bike;
    }

    /** A confirmed reservation of a new bike by the rider, starting in two minutes; returns its id. */
    private String reservation(AppUser rider) throws Exception {
        Instant start = Instant.now().truncatedTo(ChronoUnit.MINUTES).plus(Duration.ofMinutes(2));
        return reservationStarting(rider, start);
    }

    private String reservationStarting(AppUser rider, Instant start) throws Exception {
        return JsonPath.read(mvc.perform(post("/api/reservations").header("Authorization", bearer(rider))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"bikeId\":\"%s\",\"start\":\"%s\",\"end\":\"%s\"}"
                    .formatted(availableBike(), start, start.plus(Duration.ofMinutes(30)))))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    /** Moves the reservation's start, both dates as stored, so the window is measured from a fixed instant. */
    private void moveStart(String reservation, Instant start) {
        jdbc.update("UPDATE reservations SET start_at = ?, end_at = ? WHERE id = ?",
            Timestamp.from(start), Timestamp.from(start.plus(Duration.ofHours(1))), reservation);
    }

    /** Moves the reservation's period so that it started {@code minutes} minutes ago. */
    private void startedMinutesAgo(String reservation, long minutes) {
        jdbc.update("UPDATE reservations SET start_at = now() - make_interval(mins => ?), "
            + "end_at = now() + interval '1 hour' WHERE id = ?", (int) minutes, reservation);
    }

    /** Gives the rider {@code count} reservations that each expire as a NO_SHOW; returns the last one's id. */
    private String missReservations(AppUser rider, int count) throws Exception {
        String last = null;
        for (int i = 0; i < count; i++) {
            last = reservation(rider);
            startedMinutesAgo(last, 16);
            expiryJob.run();
        }
        return last;
    }

    private String finesOf(AppUser rider) throws Exception {
        return mvc.perform(get("/api/fines").header("Authorization", bearer(rider)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private void payAllFinesOf(AppUser rider) {
        jdbc.update("UPDATE fines SET status = 'PAID' WHERE user_id = ?", rider.getId());
    }

    /** The refused request left its no-show and the fine it created committed, visible on the fines list. */
    private void assertNoShowAndFineKept(AppUser rider, String reservation) throws Exception {
        assertThat(jdbc.queryForObject("SELECT status FROM reservations WHERE id = ?", String.class, reservation))
            .isEqualTo("NO_SHOW");
        String fines = finesOf(rider);
        assertThat(JsonPath.<List<Object>>read(fines, "$[?(@.type == 'NO_SHOW')]")).hasSize(1);
        assertThat(JsonPath.<List<String>>read(fines, "$[?(@.type == 'NO_SHOW')].reservationId"))
            .containsExactly(reservation);
    }

    @Test
    @DisplayName("The third no-show within the window is fined 2.00 EUR (BR-21)")
    void testThirdNoShowIsFined() throws Exception {
        AppUser rider = user(Role.END_USER);
        String thirdReservation = missReservations(rider, 3);

        String fines = finesOf(rider);

        assertThat(JsonPath.<List<Object>>read(fines, "$")).hasSize(1);
        assertThat(JsonPath.<String>read(fines, "$[0].type")).isEqualTo("NO_SHOW");
        assertThat(JsonPath.<String>read(fines, "$[0].reason")).isEqualTo("3 no-shows in the window");
        assertThat(JsonPath.<String>read(fines, "$[0].status")).isEqualTo("UNPAID");
        assertThat((Double) JsonPath.read(fines, "$[0].amount")).isEqualTo(2.00);
        assertThat(JsonPath.<String>read(fines, "$[0].reservationId")).isEqualTo(thirdReservation);
    }

    @Test
    @DisplayName("A ride cannot start on an overdue reservation that becomes a fined no-show, and the no-show is kept (BR-09, BR-23)")
    void testNoShowFineBlocksRideStart() throws Exception {
        AppUser rider = user(Role.END_USER);
        missReservations(rider, 2);
        String bike = availableBike();
        Instant start = Instant.now().truncatedTo(ChronoUnit.MINUTES).plus(Duration.ofMinutes(1));
        String reservation = JsonPath.read(mvc.perform(post("/api/reservations").header("Authorization", bearer(rider))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"bikeId\":\"%s\",\"start\":\"%s\",\"end\":\"%s\"}"
                    .formatted(bike, start, start.plus(Duration.ofMinutes(30)))))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        startedMinutesAgo(reservation, 16);

        mvc.perform(post("/api/rides").header("Authorization", bearer(rider))
                .contentType(MediaType.APPLICATION_JSON).content("{\"bikeId\":\"%s\"}".formatted(bike)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("unpaid fines"));

        assertNoShowAndFineKept(rider, reservation);
        assertThat(jdbc.queryForObject("SELECT state FROM bikes WHERE id = ?", String.class, bike))
            .isEqualTo("AVAILABLE");
    }

    @Test
    @DisplayName("The second no-show in the window warns the user without fining them (BR-21)")
    void testSecondNoShowWarns() throws Exception {
        AppUser rider = user(Role.END_USER);
        missReservations(rider, 2);

        assertThat(JsonPath.<List<Object>>read(finesOf(rider), "$")).isEmpty();
        mvc.perform(get("/api/fines/no-shows").header("Authorization", bearer(rider)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.noShowsInWindow").value(2))
            .andExpect(jsonPath("$.warned").value(true));
    }

    @Test
    @DisplayName("The first no-show in the window neither warns nor fines the user (BR-21)")
    void testFirstNoShowDoesNotWarn() throws Exception {
        AppUser rider = user(Role.END_USER);
        missReservations(rider, 1);

        mvc.perform(get("/api/fines/no-shows").header("Authorization", bearer(rider)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.noShowsInWindow").value(1))
            .andExpect(jsonPath("$.warned").value(false));
        assertThat(JsonPath.<List<Object>>read(finesOf(rider), "$")).isEmpty();
    }

    @Test
    @DisplayName("A third no-show expired while reserving blocks that new reservation with unpaid fines (BR-21, BR-23)")
    void testLazilyExpiredThirdNoShowBlocksNewReservation() throws Exception {
        AppUser rider = user(Role.END_USER);
        missReservations(rider, 2);
        String third = reservation(rider);
        startedMinutesAgo(third, 16);

        Instant start = Instant.now().truncatedTo(ChronoUnit.MINUTES).plus(Duration.ofMinutes(2));
        mvc.perform(post("/api/reservations").header("Authorization", bearer(rider))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"bikeId\":\"%s\",\"start\":\"%s\",\"end\":\"%s\"}"
                    .formatted(availableBike(), start, start.plus(Duration.ofMinutes(30)))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("unpaid fines"));

        assertNoShowAndFineKept(rider, third);
    }

    @Test
    @DisplayName("A third no-show expired while starting a ride blocks that ride with unpaid fines (BR-21, BR-23)")
    void testLazilyExpiredThirdNoShowBlocksStartRide() throws Exception {
        AppUser rider = user(Role.END_USER);
        missReservations(rider, 2);
        String third = reservation(rider);
        startedMinutesAgo(third, 16);
        String bike = availableBike();

        mvc.perform(post("/api/rides").header("Authorization", bearer(rider))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"bikeId\":\"%s\"}".formatted(bike)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("unpaid fines"));

        assertNoShowAndFineKept(rider, third);
        mvc.perform(get("/api/rides").header("Authorization", bearer(rider)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/bikes/" + bike).header("Authorization", operator()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("AVAILABLE"));
    }

    @Test
    @DisplayName("A third no-show expired while subscribing is refused with unpaid fines (BR-21, BR-23)")
    void testLazilyExpiredThirdNoShowBlocksSubscription() throws Exception {
        AppUser rider = user(Role.END_USER);
        missReservations(rider, 2);
        String third = reservation(rider);
        startedMinutesAgo(third, 16);
        api.noFreePlanBike("ADAPTED_BIKE");

        api.subscribe(rider, "MONTH", "ADAPTED_BIKE")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("unpaid fines"));

        assertNoShowAndFineKept(rider, third);
        mvc.perform(get("/api/waiting-list-requests").header("Authorization", bearer(rider)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("Each no-show after the third in the window is fined too (BR-21)")
    void testEachFurtherNoShowIsFined() throws Exception {
        AppUser rider = user(Role.END_USER);
        missReservations(rider, 3);
        payAllFinesOf(rider);

        missReservations(rider, 1);

        String fines = finesOf(rider);
        assertThat(JsonPath.<List<Object>>read(fines, "$[?(@.type == 'NO_SHOW')]")).hasSize(2);
        assertThat(JsonPath.<List<Object>>read(fines, "$[?(@.type == 'NO_SHOW' && @.amount == 2.00)]"))
            .hasSize(2);
    }

    @Test
    @DisplayName("One reservation is fined at most once, so a repeated expiry cannot charge twice (BR-21)")
    void testOneFinePerReservation() throws Exception {
        AppUser rider = user(Role.END_USER);
        String thirdReservation = missReservations(rider, 3);
        String insert = "INSERT INTO fines (id, user_id, type, amount, reason, reservation_id, status, created_at) "
            + "VALUES (?, ?, 'NO_SHOW', 2.00, '3 no-shows in the window', ?, 'UNPAID', now())";

        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID().toString(), rider.getId(), thirdReservation))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("A no-show exactly 30 days old is still counted (BR-21)")
    void testNoShowOnTheWindowBoundary() throws Exception {
        AppUser rider = user(Role.END_USER);
        Instant base = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.set(base);
        String boundary = reservation(rider);
        moveStart(boundary, base.minus(Duration.ofDays(30)));
        expiryJob.run();

        missReservationsAt(rider, 2, base);

        assertThat(JsonPath.<List<Object>>read(finesOf(rider), "$")).hasSize(1);
    }

    @Test
    @DisplayName("A no-show one second older than the 30-day window is not counted (BR-21)")
    void testNoShowOlderThanTheWindow() throws Exception {
        AppUser rider = user(Role.END_USER);
        Instant base = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.set(base);
        String old = reservation(rider);
        moveStart(old, base.minus(Duration.ofDays(30)).minusSeconds(1));
        expiryJob.run();

        missReservationsAt(rider, 2, base);

        assertThat(JsonPath.<List<Object>>read(finesOf(rider), "$")).isEmpty();
        mvc.perform(get("/api/fines/no-shows").header("Authorization", bearer(rider)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.noShowsInWindow").value(2))
            .andExpect(jsonPath("$.warned").value(true));
    }

    /** {@code count} reservations that expire as a NO_SHOW at {@code now}, independently of the database's clock. */
    private String missReservationsAt(AppUser rider, int count, Instant now) throws Exception {
        String last = null;
        for (int i = 0; i < count; i++) {
            last = reservation(rider);
            moveStart(last, now.minus(Duration.ofMinutes(16)));
            expiryJob.run();
        }
        return last;
    }

    @Test
    @DisplayName("A reservation cancelled before its start is never a no-show and is never fined (BR-09)")
    void testCancelledNeverCounts() throws Exception {
        AppUser rider = user(Role.END_USER);

        for (int i = 0; i < 3; i++) {
            String reservation = reservation(rider);
            mvc.perform(post("/api/reservations/" + reservation + "/cancel").header("Authorization", bearer(rider)))
                .andExpect(status().isOk());
        }

        assertThat(JsonPath.<List<Object>>read(finesOf(rider), "$")).isEmpty();
        mvc.perform(get("/api/fines/no-shows").header("Authorization", bearer(rider)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.noShowsInWindow").value(0))
            .andExpect(jsonPath("$.warned").value(false));
    }

    @Test
    @DisplayName("Reading the no-show standing without a token is 401")
    void testStandingAnonymous() throws Exception {
        mvc.perform(get("/api/fines/no-shows")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Only end users see their no-show standing: any other role is 403")
    @EnumSource(value = Role.class, names = "END_USER", mode = EnumSource.Mode.EXCLUDE)
    void testStandingWrongRole(Role role) throws Exception {
        mvc.perform(get("/api/fines/no-shows").header("Authorization", bearer(user(role))))
            .andExpect(status().isForbidden());
    }
}
