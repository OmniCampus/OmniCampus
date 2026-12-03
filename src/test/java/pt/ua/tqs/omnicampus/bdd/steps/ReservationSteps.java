package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.integration.MutableClock;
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
    private final FleetFixture fleet;

    private final List<HttpResponse<String>> concurrent = new ArrayList<>();

    public ReservationSteps(ApiSession api, JwtTokenProvider tokens, JdbcTemplate jdbc, MutableClock clock,
                            ReservationRules rules, FleetFixture fleet) {
        this.api = api;
        this.tokens = tokens;
        this.jdbc = jdbc;
        this.clock = clock;
        this.rules = rules;
        this.fleet = fleet;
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
        fleet.availableBike(terminal);
    }

    @Given("a single available e-bike at the terminal {string}")
    public void aSingleAvailableEBikeAtTheTerminal(String terminal) {
        fleet.availableBike(terminal);
    }

    @Given("the maximum short reservation is {int} minutes")
    public void theMaximumShortReservationIs(int minutes) {
        assertThat(rules.maxDuration()).isEqualTo(Duration.ofMinutes(minutes));
    }

    @When("I reserve it from {hourMinute} to {hourMinute} today")
    public void iReserveItFromToToday(LocalTime start, LocalTime end) {
        reserve(fleet.myToken(), fleet.bike(), today(start), today(end));
    }

    @Then("the reservation is confirmed")
    public void theReservationIsConfirmed() {
        assertThat(api.status()).isEqualTo(201);
        JsonNode reservation = api.json();
        assertThat(reservation.get("status").asString()).isEqualTo("CONFIRMED");
        assertThat(reservation.get("bikeId").asString()).isEqualTo(fleet.bike());
        assertThat(reservation.get("id").asString()).isNotBlank();
    }

    /** The state of the bike the scenario is about; also used by the ride and plan scenarios. */
    @Then("the bike state is {string}")
    public void theBikeStateIs(String state) {
        assertThat(fleet.bikeAsOperator(fleet.bike()).get("state").asString()).isEqualTo(state);
    }

    // ---- Period longer than the maximum

    @When("I reserve a bike from {hourMinute} to {hourMinute}")
    public void iReserveABikeFromTo(LocalTime start, LocalTime end) {
        reserve(fleet.myToken(), fleet.availableBike("Library"), today(start), today(end));
    }

    @Then("the reservation is rejected with the message {string}")
    public void theReservationIsRejectedWithTheMessage(String message) {
        theReservationIsRejected();
        assertThat(api.json().get("detail").asString()).isEqualTo(message);
    }

    // ---- Two users reserve the same bike at the same time

    @When("two users reserve it concurrently")
    public void twoUsersReserveItConcurrently() throws Exception {
        List<String> riders = List.of(fleet.newEndUser(), fleet.newEndUser());
        CountDownLatch start = new CountDownLatch(1);
        String body = body(fleet.bike(), today(LocalTime.of(14, 0)), today(LocalTime.of(15, 0)));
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
            Long.class, fleet.bike())).isEqualTo(1);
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
        reserve(fleet.myToken(), fleet.availableBike("Library"), today(LocalTime.of(14, 0)), today(LocalTime.of(15, 0)));
        assertThat(api.status()).isEqualTo(201);
    }

    @When("I reserve another bike")
    public void iReserveAnotherBike() {
        reserve(fleet.myToken(), fleet.availableBike("Residences"), today(LocalTime.of(14, 30)),
            today(LocalTime.of(15, 30)));
    }

    @Then("the reservation is rejected")
    public void theReservationIsRejected() {
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.contentType()).startsWith("application/problem+json");
        assertThat(api.json().get("detail").asString()).isNotBlank();
    }

    // ---- Period that starts too far ahead

    @Given("a reservation can start at most {int} hours ahead")
    public void aReservationCanStartAtMostHoursAhead(int hours) {
        assertThat(rules.maxLeadTime()).isEqualTo(Duration.ofHours(hours));
    }

    /** With the clock at 13:00, "15:00 tomorrow" is 26 hours ahead (24 hours after 15:00 today). */
    @When("I reserve a bike from {hourMinute} to {hourMinute} tomorrow")
    public void iReserveABikeFromToTomorrow(LocalTime start, LocalTime end) {
        reserve(fleet.myToken(), fleet.availableBike("Library"), today(start).plus(Duration.ofDays(1)),
            today(end).plus(Duration.ofDays(1)));
    }

    // ---- Period in the past

    @When("I reserve a bike for a period that starts in the past")
    public void iReserveABikeForAPeriodThatStartsInThePast() {
        Instant now = clock.instant();
        reserve(fleet.myToken(), fleet.availableBike("Library"), now.minus(Duration.ofHours(1)),
            now.plus(Duration.ofMinutes(30)));
    }

    // ---- helpers

    private Instant today(LocalTime time) {
        return LocalDate.ofInstant(clock.instant(), CAMPUS).atTime(time).atZone(CAMPUS).toInstant();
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
}
