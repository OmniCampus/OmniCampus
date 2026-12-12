package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-83. Rides, tickets, plans and fines are made through the REST API with the business clock moved to
 * the scenario's day (campus time zone); the client manager reads the KPIs through the API.
 */
public class BusinessKpiSteps {

    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;

    private String managerToken;
    private LocalDate day;
    private JsonNode before;
    private JsonNode kpis;
    private int waitingTier;

    public BusinessKpiSteps(ApiSession api, FleetFixture fleet, MutableClock clock) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
    }

    private static Instant at(LocalDate date, int hour, int minute) {
        return date.atTime(LocalTime.of(hour, minute)).atZone(CAMPUS).toInstant();
    }

    // ---- reading the KPIs

    @Given("the KPIs of {isoDate} were read the next day at noon")
    public void iReadTheKpisBefore(LocalDate date) {
        iReadTheKpisOf(date);
        before = kpis;
    }

    @When("I read the KPIs of {isoDate} the next day at noon")
    public void iReadTheKpisOf(LocalDate date) {
        day = date;
        clock.set(at(date.plusDays(1), 12, 0));
        read(date, date);
        assertThat(api.status()).isEqualTo(200);
    }

    @Given("the KPIs of today were read")
    public void iReadTodaysKpisBefore() {
        iReadTodaysKpis();
        before = kpis;
    }

    @When("I read the KPIs of today")
    public void iReadTodaysKpis() {
        clock.reset();
        day = LocalDate.now(CAMPUS);
        read(day, day);
        assertThat(api.status()).isEqualTo(200);
    }

    @When("I read the KPIs from {isoDate} to {isoDate}")
    public void iReadTheKpisFromTo(LocalDate from, LocalDate to) {
        read(from, to);
    }

    @Then("the KPIs are refused with {string}")
    public void theKpisAreRefusedWith(String message) {
        assertThat(api.status()).isEqualTo(400);
        assertThat(api.json().get("detail").asString()).isEqualTo(message);
    }

    // ---- utilization and uses

    @Given("two short-use {string} rides of {int} hours from {string} on {isoDate}")
    public void twoRides(String type, int hours, String terminal, LocalDate date) {
        for (int start : new int[] {8, 14}) {
            clock.set(at(date, start, 0));
            String bike = fleet.availableBike(terminal, type);
            String rider = fleet.tokenFor(fleet.newEndUser(), Role.END_USER);
            api.token(rider);
            api.send("POST", "/api/rides", Map.of("bikeId", bike));
            assertThat(api.status()).as("ride started").isEqualTo(201);
            String ride = api.json().get("id").asString();
            clock.set(at(date, start + hours, 0));
            api.token(rider);
            api.send("PATCH", "/api/rides/" + ride, Map.of("terminalId", fleet.terminal(terminal)));
            assertThat(api.status()).as("ride ended").isEqualTo(200);
        }
    }

    @Then("the short-use {string} bikes were in use {int} hours more that day, as a share of their fleet time")
    public void theBikesWereInUseMore(String type, int hours) {
        JsonNode now = utilization(kpis, type);
        BigDecimal added = now.get("shortUseInUseHours").decimalValue().subtract(hoursBefore(type));
        assertThat(added).isEqualByComparingTo(BigDecimal.valueOf(hours));
        BigDecimal fleetHours = BigDecimal.valueOf(now.get("shortUseBikes").asLong() * 24);
        assertThat(now.get("shortUseInUsePercent").decimalValue()).isEqualByComparingTo(
            now.get("shortUseInUseHours").decimalValue().multiply(BigDecimal.valueOf(100))
                .divide(fleetHours, 2, RoundingMode.HALF_UP));
    }

    @Then("one more {string} plan bike is held by a plan today")
    public void oneMorePlanBikeIsHeld(String type) {
        JsonNode earlier = find(before, type);
        long heldBefore = earlier == null ? 0 : earlier.get("planBikesHeld").asLong();
        assertThat(utilization(kpis, type).get("planBikesHeld").asLong()).isEqualTo(heldBefore + 1);
    }

    @Then("one more {string} plan is active")
    public void oneMorePlanIsActive(String planType) {
        assertThat(count(kpis.get("activePlans"), planType, "plans"))
            .isEqualTo(count(before.get("activePlans"), planType, "plans") + 1);
    }

    @Then("{string} has {int} uses on {isoDate}")
    public void hasUsesOn(String terminal, int uses, LocalDate date) {
        assertThat(usesOf(terminal, date)).isEqualTo(uses);
    }

    @Then("{string} has no use")
    public void hasNoUse(String terminal) {
        assertThat(usesOf(terminal, day)).isZero();
    }

    // ---- availability and repairs

    @Given("a bike was in maintenance from {int}:00 to {int}:00 on {isoDate}")
    public void aBikeWasInMaintenance(int from, int to, LocalDate date) {
        String bike = fleet.registerBike("Workshop", "E_BIKE", "SHORT");
        repaired(bike, at(date, from, 0), at(date, to, 0));
    }

    @Then("the maintenance time of that day is {int} hours more, and availability is checked against the {int} % target")
    public void theMaintenanceTimeIsMore(int hours, int target) {
        BigDecimal added = kpis.get("availability").get("days").get(0).get("maintenanceHours").decimalValue()
            .subtract(before.get("availability").get("days").get(0).get("maintenanceHours").decimalValue());
        assertThat(added).isEqualByComparingTo(BigDecimal.valueOf(hours));
        JsonNode availability = kpis.get("availability");
        assertThat(availability.get("targetPercent").asInt()).isEqualTo(target);
        assertThat(availability.get("met").asBoolean())
            .isEqualTo(availability.get("overallPercent").decimalValue().compareTo(BigDecimal.valueOf(target)) >= 0);
    }

    @Given("on {isoDate} a HIGH ticket was closed {int} hours after it opened and another one {int} hours after")
    public void twoTicketsClosed(LocalDate date, int first, int second) {
        for (int hours : new int[] {first, second}) {
            String bike = fleet.registerBike("Workshop", "E_BIKE", "SHORT");
            repaired(bike, at(date, 8, 0), at(date, 8 + hours, 0));
        }
    }

    @Then("the mean time to repair is {int} minutes and its 90th percentile {int} minutes")
    public void theMeanTimeToRepairIs(int mean, int p90) {
        assertThat(kpis.get("repairs").get("closed").asInt()).isEqualTo(2);
        assertThat(kpis.get("repairs").get("meanMinutes").asInt()).isEqualTo(mean);
        assertThat(kpis.get("repairs").get("p90Minutes").asInt()).isEqualTo(p90);
    }

    @Then("{int} % of the tickets were closed within the SLA")
    public void ofTheTicketsWereClosedWithinTheSla(int percent) {
        assertThat(kpis.get("repairs").get("withinSlaPercent").decimalValue()).isEqualByComparingTo(
            BigDecimal.valueOf(percent));
    }

    // ---- waiting list

    @Given("another user waits for a {string} plan for a {string}")
    public void anotherUserWaits(String planType, String bikeType) {
        fleet.noFreePlanBike(bikeType);
        api.token(fleet.tokenFor(fleet.newEndUser(), Role.END_USER));
        api.send("PUT", "/api/me/payment-card", Map.of("cardToken", "tok_visa"));
        api.send("POST", "/api/plans", Map.of("planType", planType, "bikeType", bikeType));
        assertThat(api.status()).isEqualTo(201);
        assertThat(api.json().get("outcome").asString()).isEqualTo("WAITING");
        waitingTier = api.json().get("waitingRequest").get("priorityTier").asInt();
    }

    @Then("the {string} waiting list has one more request in the tier of that request")
    public void theWaitingListHasOneMore(String planType) {
        assertThat(waiting(kpis, planType, waitingTier)).isEqualTo(waiting(before, planType, waitingTier) + 1);
    }

    // ---- fines

    @Given("on {isoDate} a ride ended {int} minutes late and its fine was paid")
    public void aRideEndedLateAndItsFineWasPaid(LocalDate date, int minutes) {
        clock.set(at(date, 10, 0));
        fleet.availableBike("Library");
        fleet.startMyRide();
        clock.set(Instant.parse(api.json().get("dueAt").asString()).plus(Duration.ofMinutes(minutes)));
        fleet.endMyRide("Engineering");
        api.token(fleet.myToken());
        api.send("GET", "/api/fines", null);
        JsonNode fine = api.json().get(0);
        api.send("PUT", "/api/me/payment-card", Map.of("cardToken", "tok_visa"));
        api.send("POST", "/api/fines/" + fine.get("id").asString() + "/payment", null);
        assertThat(api.status()).as("fine paid").isEqualTo(200);
        before = fine;
    }

    @Then("{int} fine was issued for its amount and {int} was paid")
    public void fineWasIssuedAndPaid(int issued, int paid) {
        JsonNode fines = kpis.get("fines");
        assertThat(fines.get("issued").asInt()).isEqualTo(issued);
        assertThat(fines.get("issuedAmount").decimalValue()).isEqualByComparingTo(before.get("amount").decimalValue());
        assertThat(fines.get("paid").asInt()).isEqualTo(paid);
    }

    @Then("contested fines are not counted until fines can be contested")
    public void contestedFinesAreNotCounted() {
        assertThat(kpis.get("fines").get("contested").isNull()).isTrue();
    }

    // ---- helpers

    private void read(LocalDate from, LocalDate to) {
        if (managerToken == null) {
            AppUser manager = fleet.newUser(Role.CLIENT_MANAGER, "Marta Pinho");
            managerToken = fleet.tokenFor(manager.getEmail(), Role.CLIENT_MANAGER);
        }
        api.token(managerToken);
        api.send("GET", "/api/kpis/business?from=" + from + "&to=" + to, null);
        if (api.status() == 200) {
            kpis = api.json();
        }
    }

    /** The operator opens a HIGH ticket for the bike at {@code opened}; a technician closes it at {@code closed}. */
    private void repaired(String bike, Instant opened, Instant closed) {
        clock.set(opened);
        api.token(fleet.operatorToken());
        api.send("POST", "/api/tickets", Map.of("bikeId", bike, "severity", "HIGH"));
        assertThat(api.status()).isEqualTo(201);
        String ticket = api.json().get("id").asString();
        AppUser technician = fleet.newUser(Role.TECHNICIAN, "Bruno Matias");
        api.send("PATCH", "/api/tickets/" + ticket + "/assignee", Map.of("technicianId", technician.getId()));
        assertThat(api.status()).isEqualTo(200);
        clock.set(closed);
        api.token(fleet.tokenFor(technician.getEmail(), Role.TECHNICIAN));
        api.send("PATCH", "/api/tickets/" + ticket + "/close", Map.of("resolution", "fixed"));
        assertThat(api.status()).isEqualTo(200);
    }

    private JsonNode utilization(JsonNode figures, String type) {
        JsonNode entry = find(figures, type);
        if (entry == null) {
            throw new AssertionError("no utilization of " + type + " on " + day);
        }
        return entry;
    }

    /** The utilization of the type on the scenario's day; a type with no bike yet has no entry. */
    private JsonNode find(JsonNode figures, String type) {
        for (JsonNode entry : figures.get("utilization")) {
            if (entry.get("bikeType").asString().equals(type) && entry.get("date").asString().equals(day.toString())) {
                return entry;
            }
        }
        return null;
    }

    private BigDecimal hoursBefore(String type) {
        JsonNode earlier = find(before, type);
        return earlier == null ? BigDecimal.ZERO : earlier.get("shortUseInUseHours").decimalValue();
    }

    private int usesOf(String terminal, LocalDate date) {
        String name = terminal + " " + fleet.suffix();
        int uses = 0;
        for (JsonNode entry : kpis.get("usesPerDay")) {
            if (entry.get("terminal").asString().equals(name) && entry.get("date").asString().equals(date.toString())) {
                uses += entry.get("rides").asInt();
            }
        }
        return uses;
    }

    private static long count(JsonNode list, String planType, String field) {
        Map<String, Long> counts = new HashMap<>();
        list.forEach(entry -> counts.put(entry.get("planType").asString(), entry.get(field).asLong()));
        return counts.getOrDefault(planType, 0L);
    }

    private static long waiting(JsonNode figures, String planType, int tier) {
        long requests = 0;
        for (JsonNode entry : figures.get("waitingList")) {
            if (entry.get("planType").asString().equals(planType) && entry.get("tier").asInt() == tier) {
                requests += entry.get("requests").asLong();
            }
        }
        return requests;
    }
}
