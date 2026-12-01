package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;
import pt.ua.tqs.omnicampus.service.ReservationRules;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Steps of SCRUM-45. Times of day are in the campus time zone, and every scenario runs with the business clock at
 * 13:00 today, so "from 14:00 to 15:30 today" is always ahead of it.
 */
public class ReservationSteps {

    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");
    private static final LocalTime SCENARIO_TIME = LocalTime.of(13, 0);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    private final ApiSession api;
    private final JwtTokenProvider tokens;
    private final JdbcTemplate jdbc;
    private final MutableClock clock;
    private final ReservationRules rules;
    private final AppUserRepository users;

    // Terminal names, frame numbers and emails are unique and the database is shared by the run.
    private final String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    private int created;
    private String me;
    private String bikeId;
    private final List<HttpResponse<String>> concurrent = new ArrayList<>();

    public ReservationSteps(ApiSession api, JwtTokenProvider tokens, JdbcTemplate jdbc, MutableClock clock,
                            ReservationRules rules, AppUserRepository users) {
        this.api = api;
        this.tokens = tokens;
        this.jdbc = jdbc;
        this.clock = clock;
        this.rules = rules;
        this.users = users;
    }

    @ParameterType("\\d{2}:\\d{2}")
    public LocalTime hourMinute(String value) {
        return LocalTime.parse(value);
    }

    @Before("@SCRUM-45")
    public void setTheClock() {
        clock.set(LocalDate.now(CAMPUS).atTime(SCENARIO_TIME).atZone(CAMPUS).toInstant());
    }

    @After("@SCRUM-45")
    public void resetTheClock() {
        clock.reset();
    }

    // ---- Successful reservation

    @Given("an available e-bike at the terminal {string}")
    public void anAvailableEBikeAtTheTerminal(String terminal) {
        bikeId = availableBike(terminal);
    }

    @Given("a single available e-bike at the terminal {string}")
    public void aSingleAvailableEBikeAtTheTerminal(String terminal) {
        bikeId = availableBike(terminal);
    }

    @Given("the maximum short reservation is {int} minutes")
    public void theMaximumShortReservationIs(int minutes) {
        assertThat(rules.maxDuration()).isEqualTo(Duration.ofMinutes(minutes));
    }

    @When("I reserve it from {hourMinute} to {hourMinute} today")
    public void iReserveItFromToToday(LocalTime start, LocalTime end) {
        reserve(myToken(), bikeId, today(start), today(end));
    }

    @Then("the reservation is confirmed")
    public void theReservationIsConfirmed() {
        assertThat(api.status()).isEqualTo(201);
        JsonNode reservation = api.json();
        assertThat(reservation.get("status").asString()).isEqualTo("CONFIRMED");
        assertThat(reservation.get("bikeId").asString()).isEqualTo(bikeId);
        assertThat(reservation.get("id").asString()).isNotBlank();
    }

    @Then("the bike state is {string}")
    public void theBikeStateIs(String state) {
        api.token(operatorToken());
        api.send("GET", "/api/bikes/" + bikeId, null);
        assertThat(api.status()).isEqualTo(200);
        assertThat(api.json().get("state").asString()).isEqualTo(state);
    }

    // ---- Period longer than the maximum

    @When("I reserve a bike from {hourMinute} to {hourMinute}")
    public void iReserveABikeFromTo(LocalTime start, LocalTime end) {
        bikeId = availableBike("Library");
        reserve(myToken(), bikeId, today(start), today(end));
    }

    @Then("the reservation is rejected with the message {string}")
    public void theReservationIsRejectedWithTheMessage(String message) {
        theReservationIsRejected();
        assertThat(api.json().get("detail").asString()).isEqualTo(message);
    }

    // ---- Two users reserve the same bike at the same time

    @When("two users reserve it concurrently")
    public void twoUsersReserveItConcurrently() throws Exception {
        List<String> riders = List.of(newEndUser(), newEndUser());
        CountDownLatch start = new CountDownLatch(1);
        String body = body(bikeId, today(LocalTime.of(14, 0)), today(LocalTime.of(15, 0)));
        // The scenario-scoped session cannot be used from the request threads.
        String baseUrl = api.baseUrl();
        try (ExecutorService pool = Executors.newFixedThreadPool(riders.size())) {
            List<CompletableFuture<HttpResponse<String>>> futures = riders.stream()
                .map(email -> CompletableFuture.supplyAsync(() -> {
                    awaitQuietly(start);
                    return post(baseUrl, email, body);
                }, pool))
                .toList();
            start.countDown();
            for (CompletableFuture<HttpResponse<String>> future : futures) {
                concurrent.add(future.get());
            }
        }
    }

    @Then("exactly one reservation is confirmed")
    public void exactlyOneReservationIsConfirmed() {
        assertThat(concurrent).filteredOn(r -> r.statusCode() == 201).hasSize(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations WHERE bike_id = ? AND status = 'CONFIRMED'",
            Long.class, bikeId)).isEqualTo(1);
    }

    @Then("the other user is told the bike is no longer available")
    public void theOtherUserIsToldTheBikeIsNoLongerAvailable() {
        HttpResponse<String> other = concurrent.stream().filter(r -> r.statusCode() != 201).findFirst().orElseThrow();
        assertThat(other.statusCode()).isEqualTo(409);
        assertThat(other.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        assertThat(JSON.readTree(other.body()).get("detail").asString()).isEqualTo("bike is no longer available");
    }

    // ---- One active reservation per user

    @Given("I already have an active reservation or ride")
    public void iAlreadyHaveAnActiveReservationOrRide() {
        reserve(myToken(), availableBike("Library"), today(LocalTime.of(14, 0)), today(LocalTime.of(15, 0)));
        assertThat(api.status()).isEqualTo(201);
    }

    @When("I reserve another bike")
    public void iReserveAnotherBike() {
        bikeId = availableBike("Residences");
        reserve(myToken(), bikeId, today(LocalTime.of(14, 30)), today(LocalTime.of(15, 30)));
    }

    @Then("the reservation is rejected")
    public void theReservationIsRejected() {
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.contentType()).startsWith("application/problem+json");
        assertThat(api.json().get("detail").asString()).isNotBlank();
    }

    // ---- Period in the past

    @When("I reserve a bike for a period that starts in the past")
    public void iReserveABikeForAPeriodThatStartsInThePast() {
        bikeId = availableBike("Library");
        Instant now = clock.instant();
        reserve(myToken(), bikeId, now.minus(Duration.ofHours(1)), now.plus(Duration.ofMinutes(30)));
    }

    // ---- helpers

    private Instant today(LocalTime time) {
        return LocalDate.ofInstant(clock.instant(), CAMPUS).atTime(time).atZone(CAMPUS).toInstant();
    }

    /**
     * Registers a terminal and a bike through the API, then makes the bike AVAILABLE with telemetry from now and a
     * charged battery: the lifecycle commands are SCRUM-72, and only bikes with fresh telemetry and enough battery
     * are available (BR-04).
     */
    private String availableBike(String terminal) {
        api.token(operatorToken());
        api.send("POST", "/api/terminals", Map.of("name", terminal + " " + suffix + " " + created++, "docks", 12,
            "latitude", 40.6310, "longitude", -8.6592));
        assertThat(api.status()).isEqualTo(201);
        String terminalId = api.json().get("id").asString();
        api.send("POST", "/api/bikes", Map.of("frameNumber", "RES-" + suffix + "-" + created++, "type", "E_BIKE",
            "usage", "SHORT", "terminalId", terminalId));
        assertThat(api.status()).isEqualTo(201);
        String id = api.json().get("id").asString();
        jdbc.update("UPDATE bikes SET state = 'AVAILABLE', last_telemetry_at = ?, battery_pct = 80 WHERE id = ?",
            Timestamp.from(clock.instant()), id);
        return id;
    }

    private void reserve(String token, String bike, Instant start, Instant end) {
        api.token(token);
        api.send("POST", "/api/reservations", Map.of("bikeId", bike, "start", start.toString(), "end", end.toString()));
    }

    private static String body(String bike, Instant start, Instant end) {
        return JSON.writeValueAsString(Map.of("bikeId", bike, "start", start.toString(), "end", end.toString()));
    }

    private HttpResponse<String> post(String baseUrl, String email, String body) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/api/reservations"))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer " + tokens.generateToken(email, Role.END_USER))
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
        try {
            return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** The end user of the scenario, created on first use. */
    private String myToken() {
        if (me == null) {
            me = newEndUser();
        }
        return tokens.generateToken(me, Role.END_USER);
    }

    private String newEndUser() {
        String email = "rider." + suffix.toLowerCase() + "." + created++ + "@uvs.example";
        users.save(new AppUser(UUID.randomUUID().toString(), email, "hash", "Rider " + suffix, Role.END_USER));
        return email;
    }

    private String operatorToken() {
        return tokens.generateToken("operator@uvs.example", Role.OPERATOR);
    }
}
