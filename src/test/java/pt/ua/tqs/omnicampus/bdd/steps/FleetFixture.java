package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import io.cucumber.spring.ScenarioScope;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.FaultEvent;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.TelemetryOutcome;
import pt.ua.tqs.omnicampus.domain.TelemetryReading;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;
import pt.ua.tqs.omnicampus.service.TelemetryPort;
import tools.jackson.databind.JsonNode;

/**
 * The fleet of one scenario, shared by the step classes from SCRUM-50 on: terminals, bikes and accounts registered
 * through the API, and telemetry sent through the telemetry port, as the in-memory adapter of SCRUM-81 does. Names,
 * frame numbers and emails get a per-scenario suffix, because the database is shared by the whole run.
 */
@Component
@ScenarioScope
public class FleetFixture {

    /** A bike that reports this battery is comfortably above the reservation threshold (BR-04). */
    public static final int CHARGED = 80;

    /** The password of every account registered here. */
    public static final String PASSWORD = "securepassword123";

    private static final String FIRST_ADMIN = "first.admin@uvs.example";

    private final ApiSession api;
    private final JwtTokenProvider tokens;
    private final JdbcTemplate jdbc;
    private final TelemetryPort telemetry;
    private final AppUserRepository users;
    private final Clock clock;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    private final Map<String, String> terminalIds = new HashMap<>();
    private final Map<String, String> frameNumbers = new HashMap<>();
    private final Map<String, Instant> lastReadings = new HashMap<>();
    private int created;
    private String bikeId;
    private String rideId;
    private String me;
    private Runnable deactivation;

    public FleetFixture(ApiSession api, JwtTokenProvider tokens, JdbcTemplate jdbc, TelemetryPort telemetry,
                        AppUserRepository users, Clock clock) {
        this.api = api;
        this.tokens = tokens;
        this.jdbc = jdbc;
        this.telemetry = telemetry;
        this.users = users;
        this.clock = clock;
    }

    // ---- terminals

    /** The terminal with this Gherkin name, registered with 12 docks on first use. */
    public String terminal(String name) {
        return terminalIds.containsKey(name) ? terminalIds.get(name) : terminal(name, 12);
    }

    /** Registers the terminal with this Gherkin name and number of docks. */
    public String terminal(String name, int docks) {
        return terminal(name, docks, 40.6310, -8.6592);
    }

    /** Registers the terminal with this Gherkin name at a given location. */
    public String terminal(String name, int docks, double latitude, double longitude) {
        String id = asOperator(() -> {
            api.send("POST", "/api/terminals", Map.of("name", name + " " + suffix, "docks", docks,
                "latitude", latitude, "longitude", longitude));
            assertThat(api.status()).as("terminal registered").isEqualTo(201);
            return api.json().get("id").asString();
        });
        terminalIds.put(name, id);
        return id;
    }

    /**
     * Deactivates the terminal as the operator (SCRUM-70) and returns the response status. The only place that sends
     * the deactivation request, so both the terminal and the map scenarios go through it.
     */
    public int deactivateTerminal(String terminalId) {
        return asOperator(() -> {
            api.send("PATCH", "/api/terminals/" + terminalId + "/deactivate", null);
            return api.status();
        });
    }

    /** The terminal as an end user sees it in the list, or null if it is not listed. */
    public JsonNode listedTerminal(String name) {
        String id = terminalIds.get(name);
        for (JsonNode t : api.json()) {
            if (t.get("id").asString().equals(id)) {
                return t;
            }
        }
        return null;
    }

    // ---- bikes

    /** Registers a bike of this type and pool at the terminal; it starts in MAINTENANCE (BR-26). */
    public String registerBike(String terminal, String type, String usage) {
        return registerBike(terminal, type, usage, "FX-" + suffix + "-" + created++);
    }

    /** Registers a bike with this frame number; the Gherkin's frame numbers get the scenario suffix. */
    public String registerBike(String terminal, String type, String usage, String frame) {
        String terminalId = terminal(terminal);
        bikeId = asOperator(() -> {
            api.send("POST", "/api/bikes", Map.of("frameNumber", frame, "type", type, "usage", usage,
                "terminalId", terminalId));
            assertThat(api.status()).as("bike registered").isEqualTo(201);
            return api.json().get("id").asString();
        });
        frameNumbers.put(bikeId, frame);
        return bikeId;
    }

    /** A short-use e-bike docked at the terminal, AVAILABLE and reporting a charged battery now. */
    public String availableBike(String terminal) {
        return availableBike(terminal, "E_BIKE");
    }

    /** A short-use bike of this type, AVAILABLE and reporting a charged battery now. */
    public String availableBike(String terminal, String type) {
        String id = registerBike(terminal, type, "SHORT");
        activate(id);
        report(id, CHARGED, false, terminal, now());
        return id;
    }

    /** A plan bike of this type, docked and activated: free for a new plan (SCRUM-51). */
    public String freePlanBike(String type) {
        String id = registerBike("Plans", type, "PLAN");
        activate(id);
        return id;
    }

    /** Activates a bike, as the operator does (SCRUM-72): from MAINTENANCE to AVAILABLE. */
    public void activate(String id) {
        command(id, "activate");
    }

    /** Sends a lifecycle command of the operator for the bike and returns the response status. */
    public int command(String id, String command) {
        return asOperator(() -> {
            api.send("PATCH", "/api/bikes/" + id + "/" + command, null);
            return api.status();
        });
    }

    /** What "it" is in "When I deactivate it": the terminal or bike the scenario is about. */
    public void onDeactivate(Runnable deactivation) {
        this.deactivation = deactivation;
    }

    public void deactivateIt() {
        assertThat(deactivation).as("something to deactivate").isNotNull();
        deactivation.run();
    }

    public String frameNumberOf(String id) {
        return frameNumbers.get(id);
    }

    /** The bike the scenario is about: the last one registered. */
    public String bike() {
        return bikeId;
    }

    /** The bike as the operator sees it. */
    public JsonNode bikeAsOperator(String id) {
        api.token(operatorToken());
        api.send("GET", "/api/bikes/" + id, null);
        assertThat(api.status()).isEqualTo(200);
        return api.json();
    }

    /**
     * Makes every free plan bike of the type busy, as a scenario about a scarce type needs (SCRUM-51, SCRUM-54). The
     * database is shared by the whole run, so other scenarios and tests may have left free plan bikes behind; an offer
     * left for one of them would end at its deadline and release it (SCRUM-56), so those go out of service as well.
     * Written directly: no endpoint lists the plan bikes or the offers of everyone.
     */
    public void noFreePlanBike(String type) {
        endRequests(type, "OFFERED");
        jdbc.update("UPDATE bikes SET state = 'MAINTENANCE' WHERE bike_usage = 'PLAN' AND type = ? AND state = 'AVAILABLE'",
            type);
    }

    /**
     * Nobody waiting for the type and no offer open. Other tests leave requests in the shared database, and a bike
     * freed by the scenario would be offered to them. Written directly: only the applicant can leave the list
     * (SCRUM-86), and no endpoint says who the applicants of the other tests are.
     */
    public void emptyWaitingList(String type) {
        endRequests(type, "WAITING");
        endRequests(type, "OFFERED");
    }

    private void endRequests(String type, String status) {
        jdbc.update("UPDATE bikes SET state = 'MAINTENANCE' WHERE id IN (SELECT offered_bike_id"
            + " FROM waiting_list_requests WHERE bike_type = ? AND status = ?)", type, status);
        jdbc.update("UPDATE waiting_list_requests SET status = 'EXPIRED', offered_bike_id = NULL,"
            + " offer_expires_at = NULL WHERE bike_type = ? AND status = ?", type, status);
    }

    // ---- rides

    /** Starts a ride of the scenario's user on the current bike; returns the ride id. */
    public String startMyRide() {
        api.token(myToken());
        api.send("POST", "/api/rides", Map.of("bikeId", bikeId));
        assertThat(api.status()).as("ride started").isEqualTo(201);
        rideId = api.json().get("id").asString();
        return rideId;
    }

    /** Ends the scenario user's ride at the terminal. */
    public JsonNode endMyRide(String terminal) {
        api.token(myToken());
        api.send("PATCH", "/api/rides/" + rideId, Map.of("terminalId", terminal(terminal)));
        assertThat(api.status()).as("ride ended").isEqualTo(200);
        return api.json();
    }

    // ---- telemetry

    /**
     * Sends a telemetry reading through the telemetry port. Readings of one bike must be newer than the last one
     * (BR-32), so a reading at the same instant as the previous one is moved one millisecond later.
     */
    public void report(String id, int battery, boolean charging, String terminal, Instant at) {
        Instant last = lastReadings.get(id);
        Instant timestamp = last != null && !at.isAfter(last) ? last.plusMillis(1) : at;
        String terminalId = terminal == null ? null : terminal(terminal);
        TelemetryOutcome outcome = telemetry.accept(new TelemetryReading(frameNumbers.get(id), timestamp, battery,
            charging, 40.6310, -8.6592, terminalId, terminalId != null));
        assertThat(outcome).as("telemetry applied").isEqualTo(TelemetryOutcome.APPLIED);
        lastReadings.put(id, timestamp);
    }

    public Instant now() {
        return clock.instant();
    }

    /** Reports a fault of the bike through the telemetry port, as the in-memory adapter does (SCRUM-82). */
    public void reportFault(String id, String code) {
        TelemetryOutcome outcome = telemetry.acceptFault(new FaultEvent(frameNumbers.get(id), clock.instant(), code));
        assertThat(outcome).as("fault accepted").isEqualTo(TelemetryOutcome.APPLIED);
    }

    // ---- users

    /** The end user of the scenario, created on first use. */
    public String me() {
        if (me == null) {
            me = newEndUser();
        }
        return me;
    }

    public String myToken() {
        return tokens.generateToken(me(), Role.END_USER);
    }

    public String newEndUser() {
        return newUser(Role.END_USER, "Rider " + suffix).getEmail();
    }

    /** Registers an account as anyone does; an admin then gives it its role, if it is not an end user (SCRUM-69). */
    public AppUser newUser(Role role, String fullName) {
        String email = role.name().toLowerCase().replace('_', '.') + "." + suffix.toLowerCase() + "." + created++
            + "@uvs.example";
        return api.aside(() -> {
            api.token(null);
            api.send("POST", "/api/auth/register", Map.of("email", email, "password", PASSWORD, "fullName", fullName));
            assertThat(api.status()).as("account registered").isEqualTo(201);
            String id = api.json().get("id").asString();
            if (role != Role.END_USER) {
                asFirstAdmin("/api/users/" + id + "/role", Map.of("role", role.name()));
            }
            return new AppUser(id, email, "", fullName, role);
        });
    }

    /** An admin disables the account (SCRUM-69). */
    public void disableAccount(String id) {
        api.aside(() -> {
            asFirstAdmin("/api/users/" + id + "/status", Map.of("enabled", false));
            return null;
        });
    }

    private void asFirstAdmin(String path, Map<String, Object> change) {
        api.token(tokenFor(firstAdmin(), Role.ADMIN));
        api.send("PATCH", path, change);
        assertThat(api.status()).as("account changed by an admin").isEqualTo(200);
    }

    /**
     * The admin who gives the others their roles. The only account written directly: registration creates end users and
     * only an admin changes a role, so the first one cannot come from the API.
     */
    private String firstAdmin() {
        return users.findByEmail(FIRST_ADMIN).orElseGet(() -> users.save(new AppUser(UUID.randomUUID().toString(),
            FIRST_ADMIN, "hash", "First Admin", Role.ADMIN))).getEmail();
    }

    public String tokenFor(String email, Role role) {
        return tokens.generateToken(email, role);
    }

    /** Runs a setup call as an operator, then gives the session back the token of the scenario's user. */
    private <T> T asOperator(Supplier<T> call) {
        String previous = api.token();
        api.token(operatorToken());
        try {
            return call.get();
        } finally {
            api.token(previous);
        }
    }

    public String operatorToken() {
        return tokens.generateToken("operator@uvs.example", Role.OPERATOR);
    }

    public String suffix() {
        return suffix;
    }
}
