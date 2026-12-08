package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.function.Predicate;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.adapter.mqtt.MqttTelemetryAdapter;
import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** The MQTT adapter against a real broker, and the conditional update behind it (SCRUM-81). */
class TelemetryIngestionIT extends AbstractOmniCampusIT {

    private static MqttTestPublisher publisher;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private MqttTelemetryAdapter adapter;

    @Autowired
    private BikeRepository bikes;

    @Autowired
    private TerminalRepository terminals;

    @Autowired
    private TransactionTemplate transactions;

    @DynamicPropertySource
    static void mqttProperties(DynamicPropertyRegistry registry) {
        registry.add("app.telemetry.mqtt.enabled", () -> "true");
        registry.add("app.telemetry.mqtt.url", MosquittoTestContainer::url);
        registry.add("app.telemetry.mqtt.retry-interval", () -> "500ms");
    }

    @BeforeAll
    static void connectPublisher() {
        publisher = new MqttTestPublisher(MosquittoTestContainer.url());
    }

    @AfterAll
    static void closePublisher() throws Exception {
        publisher.close();
    }

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private String operator() {
        return "Bearer " + tokenProvider.generateToken("operator@uvs.example", Role.OPERATOR);
    }

    private String create(String path, String body) throws Exception {
        String json = mvc.perform(post(path).header("Authorization", operator())
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.id");
    }

    private String bikeJson(String id) throws Exception {
        return mvc.perform(get("/api/bikes/" + id).header("Authorization", operator()))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
    }

    @Test
    @DisplayName("A message published on fleet/{id}/telemetry updates the bike seen through the API")
    void testPublishedMessageUpdatesBike() throws Exception {
        String terminalId = create("/api/terminals", """
            {"name":"%s","docks":10,"latitude":40.631,"longitude":-8.659}""".formatted(unique("Library")));
        String frame = unique("UVS");
        String bikeId = create("/api/bikes", """
            {"frameNumber":"%s","type":"E_BIKE","usage":"SHORT","terminalId":"%s"}""".formatted(frame, terminalId));
        Instant at = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        awaitSubscribed();

        publisher.publish("fleet/" + frame + "/telemetry", """
            {"vehicleId":"%s","timestamp":"%s","batteryPct":64,"charging":true,"lat":40.631,"lon":-8.659,
             "terminalId":"%s","locked":true}""".formatted(frame, at, terminalId));

        String json = awaitBike(bikeId, b -> JsonPath.read(b, "$.batteryPct") != null);
        assertThat((Integer) JsonPath.read(json, "$.batteryPct")).isEqualTo(64);
        assertThat((String) JsonPath.read(json, "$.terminalId")).isEqualTo(terminalId);
        assertThat((Boolean) JsonPath.read(json, "$.charging")).isTrue();
        assertThat((Boolean) JsonPath.read(json, "$.locked")).isTrue();
        assertThat(Instant.parse(JsonPath.read(json, "$.lastTelemetryAt"))).isEqualTo(at);
    }

    @Test
    @DisplayName("A fault event published on fleet/{id}/events opens a HIGH ticket and takes the bike out of service")
    void testPublishedFaultOpensTicket() throws Exception {
        String terminalId = create("/api/terminals", """
            {"name":"%s","docks":10,"latitude":40.631,"longitude":-8.659}""".formatted(unique("Library")));
        String frame = unique("UVS");
        String bikeId = create("/api/bikes", """
            {"frameNumber":"%s","type":"E_BIKE","usage":"SHORT","terminalId":"%s"}""".formatted(frame, terminalId));
        mvc.perform(patch("/api/bikes/" + bikeId + "/activate").header("Authorization", operator()))
            .andExpect(status().isOk());
        awaitSubscribed();

        publisher.publish("fleet/" + frame + "/events", """
            {"vehicleId":"%s","timestamp":"%s","type":"FAULT","code":"BRAKE"}""".formatted(frame, Instant.now()));

        String json = awaitTickets(bikeId, tickets -> tickets.contains("\"BRAKE\""));
        assertThat((String) JsonPath.read(json, "$[0].faultCode")).isEqualTo("BRAKE");
        assertThat((String) JsonPath.read(json, "$[0].severity")).isEqualTo("HIGH");
        assertThat((String) JsonPath.read(bikeJson(bikeId), "$.state")).isEqualTo("MAINTENANCE");
    }

    @Test
    @DisplayName("Only a newer reading changes the stored telemetry, and it changes every field (BR-32)")
    void testConditionalUpdate() {
        Terminal library = terminals.saveAndFlush(new Terminal(UUID.randomUUID().toString(), unique("T"), 4, 40.6, -8.6));
        Bike bike = bikes.saveAndFlush(Bike.register(UUID.randomUUID().toString(), unique("UVS"),
            BikeType.E_BIKE, BikeUsage.SHORT, library));
        Instant t1 = Instant.parse("2026-11-26T10:00:30Z");
        long versionBefore = (long) ReflectionTestUtils.getField(bike, "version");

        int first = update(bike.getId(), 55, true, 40.61, -8.61, true, library, t1);
        int older = update(bike.getId(), 20, false, 40.62, -8.62, false, null, t1.minusSeconds(20));
        int same = update(bike.getId(), 21, false, 40.62, -8.62, false, null, t1);
        int newer = update(bike.getId(), 54, false, 40.63, -8.63, false, null, t1.plusSeconds(5));

        Bike stored = bikes.findById(bike.getId()).orElseThrow();
        assertThat(first).isEqualTo(1);
        assertThat(older).isZero();
        assertThat(same).isZero();
        assertThat(newer).isEqualTo(1);
        assertThat(stored.getBatteryPct()).isEqualTo(54);
        assertThat(stored.isCharging()).isFalse();
        assertThat(stored.getLatitude()).isEqualTo(40.63);
        assertThat(stored.getLongitude()).isEqualTo(-8.63);
        assertThat(stored.isLocked()).isFalse();
        assertThat(stored.getTerminal()).isNull();
        assertThat(stored.getLastTelemetryAt()).isEqualTo(t1.plusSeconds(5));
        // Telemetry does not touch the version that protects reservations (BR-08).
        assertThat(ReflectionTestUtils.getField(stored, "version")).isEqualTo(versionBefore);
    }

    @Test
    @DisplayName("Frame numbers are stored in upper case and found by that value (BR-27)")
    void testFindByFrameNumber() {
        Terminal depot = terminals.saveAndFlush(new Terminal(UUID.randomUUID().toString(), unique("T"), 4, 40.6, -8.6));
        String frame = unique("UVS");
        Bike bike = bikes.saveAndFlush(Bike.register(UUID.randomUUID().toString(), frame.toLowerCase(),
            BikeType.E_BIKE, BikeUsage.SHORT, depot));

        assertThat(bikes.findTelemetryStateByFrameNumber(frame)).get()
            .satisfies(state -> assertThat(state.id()).isEqualTo(bike.getId()))
            .satisfies(state -> assertThat(state.terminalId()).isEqualTo(depot.getId()))
            .satisfies(state -> assertThat(state.batteryPct()).isNull());
        assertThat(bikes.findTelemetryStateByFrameNumber("NO-SUCH-BIKE")).isEmpty();
    }

    private int update(String id, int battery, boolean charging, double lat, double lon, boolean locked,
                       Terminal terminal, Instant at) {
        Integer updated = transactions.execute(status ->
            bikes.applyTelemetry(id, battery, charging, lat, lon, locked, terminal, at, terminal == null ? null : at));
        return updated == null ? -1 : updated;
    }

    private void awaitSubscribed() throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!adapter.isSubscribed() && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertThat(adapter.isSubscribed()).as("adapter subscribed").isTrue();
    }

    private String awaitBike(String bikeId, Predicate<String> condition) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        String json = bikeJson(bikeId);
        while (!condition.test(json) && System.nanoTime() < deadline) {
            Thread.sleep(50);
            json = bikeJson(bikeId);
        }
        assertThat(condition.test(json)).as("bike updated from telemetry").isTrue();
        return json;
    }

    private String awaitTickets(String bikeId, Predicate<String> condition) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        String json = ticketsJson(bikeId);
        while (!condition.test(json) && System.nanoTime() < deadline) {
            Thread.sleep(50);
            json = ticketsJson(bikeId);
        }
        assertThat(condition.test(json)).as("ticket opened from the fault event").isTrue();
        return json;
    }

    private String ticketsJson(String bikeId) throws Exception {
        return mvc.perform(get("/api/tickets").param("bikeId", bikeId).header("Authorization", operator()))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
    }
}
