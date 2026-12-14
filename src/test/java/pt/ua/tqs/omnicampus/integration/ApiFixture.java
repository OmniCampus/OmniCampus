package pt.ua.tqs.omnicampus.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/**
 * The fleet and users of the integration tests from SCRUM-46 on, created through the API like a client would, with
 * unique names because the database is shared by the whole run. Bikes are activated by the operator (SCRUM-72) and get
 * fresh telemetry and a charged battery directly in the database, as if the simulator had reported them.
 */
public final class ApiFixture {

    /** One metre north, in degrees of latitude (a degree is 111 195 m on the mean Earth radius of GeoDistance). */
    public static final double METRE_IN_DEGREES = 1 / 111_195.0;

    private final MockMvc mvc;
    private final JwtTokenProvider tokens;
    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public ApiFixture(MockMvc mvc, JwtTokenProvider tokens, JdbcTemplate jdbc, AppUserRepository users) {
        this.mvc = mvc;
        this.tokens = tokens;
        this.jdbc = jdbc;
        this.users = users;
    }

    public static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    /** The start of a minute from now, as reservation periods are chosen. */
    public static Instant inMinutes(long minutes) {
        return Instant.now().truncatedTo(ChronoUnit.MINUTES).plus(Duration.ofMinutes(minutes));
    }

    public String bearer(String email, Role role) {
        return "Bearer " + tokens.generateToken(email, role);
    }

    public String bearer(AppUser user) {
        return bearer(user.getEmail(), user.getRole());
    }

    public String operator() {
        return bearer("operator@uvs.example", Role.OPERATOR);
    }

    public AppUser user(Role role) {
        String email = unique(role.name().toLowerCase()).toLowerCase() + "@uvs.example";
        return users.save(new AppUser(UUID.randomUUID().toString(), email, "hash", "Test " + role, role));
    }

    public AppUser endUser() {
        return user(Role.END_USER);
    }

    public String terminal(int docks) throws Exception {
        return id(mvc.perform(post("/api/terminals").header("Authorization", operator())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"%s\",\"docks\":%d,\"latitude\":40.63,\"longitude\":-8.65}"
                .formatted(unique("T"), docks))));
    }

    /** A terminal at this location, so a test can place its terminals at known distances (SCRUM-44). */
    public String terminalAt(String name, int docks, double latitude, double longitude) throws Exception {
        return id(mvc.perform(post("/api/terminals").header("Authorization", operator())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"%s\",\"docks\":%d,\"latitude\":%s,\"longitude\":%s}"
                .formatted(unique(name), docks, latitude, longitude))));
    }

    /** A bike registered at the terminal: MAINTENANCE until activated (BR-26). */
    public String bike(String terminalId, String usage) throws Exception {
        return bike(terminalId, usage, "E_BIKE");
    }

    public String bike(String terminalId, String usage, String type) throws Exception {
        return id(mvc.perform(post("/api/bikes").header("Authorization", operator())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"frameNumber\":\"%s\",\"type\":\"%s\",\"usage\":\"%s\",\"terminalId\":\"%s\"}"
                .formatted(unique("IT"), type, usage, terminalId))));
    }

    /** The number on the frame of a bike, as people read it. */
    public String frameOf(String bikeId) {
        return jdbc.queryForObject("SELECT frame_number FROM bikes WHERE id = ?", String.class, bikeId);
    }

    /**
     * A plan bike of this type, docked and activated: free for a new plan (SCRUM-51). Activating a plan bike offers it to
     * the waiting list first (SCRUM-55, BR-17), so the list of the type is emptied before.
     */
    public String freePlanBike(String type) throws Exception {
        emptyWaitingList(type);
        String bike = bike(terminal(10), "PLAN", type);
        mvc.perform(patch("/api/bikes/" + bike + "/activate").header("Authorization", operator()))
            .andExpect(status().isOk());
        return bike;
    }

    /**
     * Makes every free plan bike of this type busy, so that the next subscription for it finds none (SCRUM-51). The
     * database is shared by the run, so other tests may have left free plan bikes behind; an offer left for one of
     * them would end at its deadline and release it (SCRUM-56), so those bikes go out of service too.
     */
    public void noFreePlanBike(String type) {
        jdbc.update("UPDATE bikes SET state = 'MAINTENANCE' WHERE id IN (SELECT offered_bike_id"
            + " FROM waiting_list_requests WHERE bike_type = ? AND status = 'OFFERED')", type);
        jdbc.update("UPDATE waiting_list_requests SET status = 'EXPIRED', offered_bike_id = NULL,"
            + " offer_expires_at = NULL WHERE bike_type = ? AND status = 'OFFERED'", type);
        jdbc.update("UPDATE bikes SET state = 'MAINTENANCE' WHERE bike_usage = 'PLAN' AND type = ? AND state = 'AVAILABLE'",
            type);
    }

    /**
     * Removes the requests still waiting for a bike type. The database is shared by the run, so other tests leave
     * requests behind, and a freed plan bike would be offered to them (SCRUM-55); no test needs them later.
     */
    public void emptyWaitingList(String type) {
        jdbc.update("DELETE FROM waiting_list_requests WHERE bike_type = ? AND status = 'WAITING'", type);
    }

    public ResultActions subscribe(AppUser user, String planType, String bikeType) throws Exception {
        return mvc.perform(post("/api/plans").header("Authorization", bearer(user))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"planType\":\"%s\",\"bikeType\":\"%s\"}".formatted(planType, bikeType)));
    }

    /** A short-use bike AVAILABLE at the terminal, with fresh telemetry and a charged battery (BR-04). */
    public String availableBike(String terminalId) throws Exception {
        return availableBike(terminalId, "E_BIKE");
    }

    /** A short-use bike of this type AVAILABLE at the terminal, with fresh telemetry and a charged battery (BR-04). */
    public String availableBike(String terminalId, String type) throws Exception {
        String bike = bike(terminalId, "SHORT", type);
        mvc.perform(patch("/api/bikes/" + bike + "/activate").header("Authorization", operator()))
            .andExpect(status().isOk());
        // As if the simulator had just reported the bike (SCRUM-81).
        jdbc.update("UPDATE bikes SET last_telemetry_at = now(), battery_pct = 80 WHERE id = ?", bike);
        return bike;
    }

    public String availableBike() throws Exception {
        return availableBike(terminal(10));
    }

    public ResultActions reserve(AppUser user, String bikeId, Instant start, Instant end) throws Exception {
        return mvc.perform(post("/api/reservations").header("Authorization", bearer(user))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"bikeId\":\"%s\",\"start\":\"%s\",\"end\":\"%s\"}".formatted(bikeId, start, end)));
    }

    public ResultActions startRide(AppUser user, String bikeId) throws Exception {
        return mvc.perform(post("/api/rides").header("Authorization", bearer(user))
            .contentType(MediaType.APPLICATION_JSON).content("{\"bikeId\":\"%s\"}".formatted(bikeId)));
    }

    /** Starts a ride of a new end user on a new available bike and returns the ride id. */
    public String rideOf(AppUser rider) throws Exception {
        return id(startRide(rider, availableBike()));
    }

    public ResultActions endRide(AppUser user, String rideId, String terminalId) throws Exception {
        return mvc.perform(patch("/api/rides/" + rideId).header("Authorization", bearer(user))
            .contentType(MediaType.APPLICATION_JSON).content("{\"terminalId\":\"%s\"}".formatted(terminalId)));
    }

    public String bikeState(String bikeId) throws Exception {
        return JsonPath.read(mvc.perform(get("/api/bikes/" + bikeId).header("Authorization", operator()))
            .andReturn().getResponse().getContentAsString(), "$.state");
    }

    public static String id(ResultActions created) throws Exception {
        return JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
            "$.id");
    }
}
