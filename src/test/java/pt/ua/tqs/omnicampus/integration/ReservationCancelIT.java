package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;
import pt.ua.tqs.omnicampus.service.ReservationExpiryJob;

/** Cancelling reservations and releasing no-shows (SCRUM-48, BR-09) through the API, against PostgreSQL. */
class ReservationCancelIT extends AbstractOmniCampusIT {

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

    /** A terminal and a bike made AVAILABLE with fresh telemetry and a charged battery. */
    private String availableBike() throws Exception {
        String terminal = JsonPath.read(mvc.perform(post("/api/terminals").header("Authorization", operator())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"%s\",\"docks\":10,\"latitude\":40.63,\"longitude\":-8.65}".formatted(unique("T"))))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        String bike = JsonPath.read(mvc.perform(post("/api/bikes").header("Authorization", operator())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"frameNumber\":\"%s\",\"type\":\"E_BIKE\",\"usage\":\"SHORT\",\"terminalId\":\"%s\"}"
                    .formatted(unique("CXL"), terminal)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        jdbc.update("UPDATE bikes SET state = 'AVAILABLE', last_telemetry_at = now(), battery_pct = 80 WHERE id = ?", bike);
        return bike;
    }

    /** A confirmed reservation of the bike by the rider, starting in an hour; returns its id. */
    private String reservation(AppUser rider, String bike) throws Exception {
        Instant start = Instant.now().truncatedTo(ChronoUnit.MINUTES).plus(Duration.ofHours(1));
        return JsonPath.read(mvc.perform(post("/api/reservations").header("Authorization", bearer(rider))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"bikeId\":\"%s\",\"start\":\"%s\",\"end\":\"%s\"}"
                    .formatted(bike, start, start.plus(Duration.ofHours(1)))))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    /** Moves the reservation's period so that it started {@code minutes} minutes ago. */
    private void startedMinutesAgo(String reservation, long minutes) {
        jdbc.update("UPDATE reservations SET start_at = now() - make_interval(mins => ?), "
            + "end_at = now() + interval '1 hour' WHERE id = ?", (int) minutes, reservation);
    }

    private ResultActions cancel(String reservation, String authorization) throws Exception {
        return mvc.perform(post("/api/reservations/" + reservation + "/cancel").header("Authorization", authorization));
    }

    private String bikeState(String bike) throws Exception {
        return JsonPath.read(mvc.perform(get("/api/bikes/" + bike).header("Authorization", operator()))
            .andReturn().getResponse().getContentAsString(), "$.state");
    }

    private String statusInHistory(AppUser rider) throws Exception {
        return JsonPath.read(mvc.perform(get("/api/reservations").header("Authorization", bearer(rider)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$[0].status");
    }

    @Test
    @DisplayName("An end user cancels their reservation before its start: 200, CANCELLED, the bike AVAILABLE again")
    void testCancel() throws Exception {
        AppUser rider = user(Role.END_USER);
        String bike = availableBike();
        String reservation = reservation(rider, bike);

        cancel(reservation, bearer(rider))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(reservation))
            .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertThat(bikeState(bike)).isEqualTo("AVAILABLE");
        assertThat(statusInHistory(rider)).isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("After cancelling, the user and the bike are free for a new reservation (BR-07, BR-08)")
    void testReserveAgainAfterCancel() throws Exception {
        AppUser rider = user(Role.END_USER);
        String bike = availableBike();
        cancel(reservation(rider, bike), bearer(rider)).andExpect(status().isOk());

        assertThat(reservation(rider, bike)).isNotBlank();
        assertThat(bikeState(bike)).isEqualTo("RESERVED");
    }

    @Test
    @DisplayName("After a no-show, the user can reserve the same bike again (BR-07, BR-09)")
    void testReserveSameBikeAfterNoShow() throws Exception {
        AppUser rider = user(Role.END_USER);
        String bike = availableBike();
        String overdue = reservation(rider, bike);
        startedMinutesAgo(overdue, 16);

        assertThat(reservation(rider, bike)).isNotBlank();
        assertThat(bikeState(bike)).isEqualTo("RESERVED");
        assertThat(jdbc.queryForObject("SELECT status FROM reservations WHERE id = ?", String.class, overdue))
            .isEqualTo("NO_SHOW");
    }

    @Test
    @DisplayName("Cancelling without a token is 401")
    void testAnonymous() throws Exception {
        String reservation = reservation(user(Role.END_USER), availableBike());

        mvc.perform(post("/api/reservations/" + reservation + "/cancel")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Only end users cancel reservations: any other role is 403")
    @EnumSource(value = Role.class, names = "END_USER", mode = EnumSource.Mode.EXCLUDE)
    void testWrongRole(Role role) throws Exception {
        AppUser rider = user(Role.END_USER);
        String bike = availableBike();
        String reservation = reservation(rider, bike);

        cancel(reservation, bearer(user(role))).andExpect(status().isForbidden());

        assertThat(bikeState(bike)).isEqualTo("RESERVED");
    }

    @Test
    @DisplayName("An end user cannot cancel another user's reservation: 403, and it stays CONFIRMED (BR-02)")
    void testAnotherUsersReservation() throws Exception {
        AppUser rider = user(Role.END_USER);
        String bike = availableBike();
        String reservation = reservation(rider, bike);

        cancel(reservation, bearer(user(Role.END_USER)))
            .andExpect(status().isForbidden())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        assertThat(statusInHistory(rider)).isEqualTo("CONFIRMED");
        assertThat(bikeState(bike)).isEqualTo("RESERVED");
    }

    @Test
    @DisplayName("Cancelling an unknown reservation is 404")
    void testUnknown() throws Exception {
        cancel("no-such-reservation", bearer(user(Role.END_USER)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.detail").value("reservation not found"));
    }

    @Test
    @DisplayName("From its start time on, a reservation can no longer be cancelled: 409 (BR-09)")
    void testCancelAfterStart() throws Exception {
        AppUser rider = user(Role.END_USER);
        String bike = availableBike();
        String reservation = reservation(rider, bike);
        startedMinutesAgo(reservation, 1);

        cancel(reservation, bearer(rider))
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("reservation can only be cancelled before its start time"));
        assertThat(bikeState(bike)).isEqualTo("RESERVED");
    }

    @Test
    @DisplayName("A ride in progress cannot be cancelled, only ended at a terminal: 409")
    void testCancelRideInProgress() throws Exception {
        AppUser rider = user(Role.END_USER);
        String bike = availableBike();
        String reservation = reservation(rider, bike);
        startedMinutesAgo(reservation, 1);
        mvc.perform(post("/api/rides").header("Authorization", bearer(rider))
                .contentType(MediaType.APPLICATION_JSON).content("{\"bikeId\":\"%s\"}".formatted(bike)))
            .andExpect(status().isCreated());

        cancel(reservation, bearer(rider))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("a ride in progress cannot be cancelled"));
        assertThat(bikeState(bike)).isEqualTo("IN_USE");
    }

    @Test
    @DisplayName("The no-show check expires a reservation not started 15 minutes after its start, and frees its bike")
    void testNoShow() throws Exception {
        AppUser rider = user(Role.END_USER);
        String bike = availableBike();
        String reservation = reservation(rider, bike);
        startedMinutesAgo(reservation, 16);

        expiryJob.run();

        assertThat(statusInHistory(rider)).isEqualTo("NO_SHOW");
        assertThat(bikeState(bike)).isEqualTo("AVAILABLE");
    }

    @Test
    @DisplayName("A reservation still inside its 15 minutes is kept for its user")
    void testInsideTheGracePeriod() throws Exception {
        AppUser rider = user(Role.END_USER);
        String bike = availableBike();
        String reservation = reservation(rider, bike);
        startedMinutesAgo(reservation, 13);

        expiryJob.run();

        assertThat(statusInHistory(rider)).isEqualTo("CONFIRMED");
        assertThat(bikeState(bike)).isEqualTo("RESERVED");
    }
}
