package pt.ua.tqs.omnicampus.bdd.steps;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import org.springframework.beans.factory.ObjectProvider;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

import io.cucumber.java.After;
import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.adapter.mqtt.MqttTelemetryAdapter;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.integration.MosquittoTestContainer;
import pt.ua.tqs.omnicampus.integration.MqttTestPublisher;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;
import pt.ua.tqs.omnicampus.service.TelemetryPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Steps of SCRUM-81. By default the messages go through the real MQTT adapter (published to Mosquitto in
 * Testcontainers, as the simulator does); the replacement scenario runs the same steps through an in-memory
 * adapter that calls the telemetry port.
 */
public class TelemetrySteps {

    /** A telemetry message as the steps describe it, before any adapter turns it into a reading. */
    public record Message(String vehicleId, Instant timestamp, int batteryPct, boolean charging,
                          Double latitude, Double longitude, String terminalId, boolean locked) {
    }

    private interface Feed {
        void send(Message message);

        /** Something this adapter cannot turn into a reading. */
        void sendInvalid(String vehicleId);
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Duration WAIT = Duration.ofSeconds(10);
    private static final double LAT = 40.6310;
    private static final double LON = -8.6592;

    private final ApiSession api;
    private final JwtTokenProvider tokens;
    private final InMemoryTelemetryAdapter inMemory;
    private final ObjectProvider<MqttTelemetryAdapter> mqttAdapter;

    private MqttTestPublisher publisher;
    private Feed feed;

    // Frame numbers and terminal names are unique and the database is shared by the run.
    private final String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    private final Map<String, String> terminalIds = new HashMap<>();
    private String frameNumber;
    private String bikeId;
    private Instant lastTimestamp;
    private long before;

    public TelemetrySteps(ApiSession api, JwtTokenProvider tokens, TelemetryPort port,
                          ObjectProvider<MqttTelemetryAdapter> mqttAdapter) {
        this.api = api;
        this.tokens = tokens;
        this.inMemory = new InMemoryTelemetryAdapter(port);
        this.mqttAdapter = mqttAdapter;
        this.feed = new Feed() {
            @Override
            public void send(Message message) {
                // The payload of the integration contract (architecture proposal, 2.3); terminalId may be null.
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("vehicleId", message.vehicleId());
                payload.put("timestamp", message.timestamp().toString());
                payload.put("batteryPct", message.batteryPct());
                payload.put("charging", message.charging());
                payload.put("lat", message.latitude());
                payload.put("lon", message.longitude());
                payload.put("terminalId", message.terminalId());
                payload.put("locked", message.locked());
                mqtt().publish("fleet/" + message.vehicleId() + "/telemetry", JSON.writeValueAsString(payload));
            }

            @Override
            public void sendInvalid(String vehicleId) {
                mqtt().publish("fleet/" + vehicleId + "/telemetry", "{\"vehicleId\": \"" + vehicleId + "\", \"batteryPct\": ");
            }
        };
    }

    @ParameterType("\\d{2}:\\d{2}:\\d{2}")
    public LocalTime clockTime(String value) {
        return LocalTime.parse(value);
    }

    @After("@SCRUM-81")
    public void closePublisher() throws Exception {
        if (publisher != null) {
            publisher.close();
        }
    }

    // ---- Bike state follows telemetry

    @Given("a registered bike {string}")
    public void aRegisteredBike(String frame) {
        String depot = terminal("Depot");
        asOperator();
        frameNumber = frame + "-" + suffix;
        api.send("POST", "/api/bikes", Map.of("frameNumber", frameNumber, "type", "E_BIKE", "usage", "SHORT",
            "terminalId", depot));
        assertThat(api.status()).isEqualTo(201);
        bikeId = api.json().get("id").asString();
    }

    @When("a message reports battery {int}% docked at {string}")
    public void aMessageReportsBatteryDockedAt(int battery, String terminal) {
        String terminalId = terminal(terminal);
        lastTimestamp = now();
        feed.send(new Message(frameNumber, lastTimestamp, battery, true, LAT, LON, terminalId, true));
        awaitBike(bike -> bike.get("batteryPct").asInt(-1) == battery);
    }

    @Then("the bike shows battery {int}% at the terminal {string}")
    public void theBikeShowsBatteryAtTheTerminal(int battery, String terminal) {
        JsonNode bike = bike();
        assertThat(bike.get("batteryPct").asInt()).isEqualTo(battery);
        assertThat(bike.get("terminalId").asString()).isEqualTo(terminalIds.get(terminal));
        assertThat(bike.get("locked").asBoolean()).isTrue();
        assertThat(bike.get("charging").asBoolean()).isTrue();
        assertThat(Instant.parse(bike.get("lastTelemetryAt").asString())).isEqualTo(lastTimestamp);
    }

    // ---- Unknown bike

    @When("a message arrives for a bike that is not registered")
    public void aMessageArrivesForABikeThatIsNotRegistered() {
        before = discarded("UNKNOWN_BIKE");
        feed.send(new Message("GHOST-" + suffix, now(), 50, false, LAT, LON, null, false));
    }

    @Then("it is discarded and counted as rejected")
    public void itIsDiscardedAndCountedAsRejected() {
        awaitCounters(c -> c.get("discarded").get("UNKNOWN_BIKE").asLong() == before + 1);
    }

    // ---- Malformed message

    @When("a message with an invalid payload arrives")
    public void aMessageWithAnInvalidPayloadArrives() {
        aRegisteredBike("UVS-MALFORMED");
        before = discarded("INVALID");
        feed.sendInvalid(frameNumber);
    }

    @Then("it is discarded without stopping the ingestion of other messages")
    public void itIsDiscardedWithoutStoppingTheIngestion() {
        awaitCounters(c -> c.get("discarded").get("INVALID").asLong() == before + 1);
        feed.send(new Message(frameNumber, now(), 77, false, LAT, LON, null, false));
        awaitBike(bike -> bike.get("batteryPct").asInt(-1) == 77);
        assertThat(bike().get("terminalId").isNull()).isTrue();
    }

    // ---- Out-of-order message

    @Given("the bike's last telemetry is from {clockTime}")
    public void theBikesLastTelemetryIsFrom(LocalTime time) {
        aRegisteredBike("UVS-ORDER");
        lastTimestamp = latestPast(time);
        feed.send(new Message(frameNumber, lastTimestamp, 55, true, LAT, LON, null, true));
        awaitBike(bike -> bike.get("batteryPct").asInt(-1) == 55);
    }

    @When("a message from {clockTime} arrives")
    public void aMessageFromArrives(LocalTime time) {
        before = discarded("OUT_OF_ORDER");
        Instant older = LocalDate.ofInstant(lastTimestamp, ZoneOffset.UTC).atTime(time).toInstant(ZoneOffset.UTC);
        feed.send(new Message(frameNumber, older, 20, false, LAT + 0.001, LON, null, false));
        awaitCounters(c -> c.get("discarded").get("OUT_OF_ORDER").asLong() == before + 1);
    }

    @Then("the bike state is not changed")
    public void theBikeStateIsNotChanged() {
        JsonNode bike = bike();
        assertThat(bike.get("batteryPct").asInt()).isEqualTo(55);
        assertThat(bike.get("locked").asBoolean()).isTrue();
        assertThat(bike.get("latitude").asDouble()).isEqualTo(LAT);
        assertThat(Instant.parse(bike.get("lastTelemetryAt").asString())).isEqualTo(lastTimestamp);
    }

    // ---- Adapter can be replaced

    @Given("the business logic depends only on the telemetry port")
    public void theBusinessLogicDependsOnlyOnTheTelemetryPort() {
        JavaClasses classes = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("pt.ua.tqs.omnicampus");
        noClasses().that().resideOutsideOfPackage("..adapter..")
            .should().dependOnClassesThat().resideInAnyPackage("..adapter..", "org.eclipse.paho..")
            .because("only the MQTT adapter knows the broker and the message format")
            .check(classes);
        noClasses().that().resideInAPackage("..adapter..")
            .should().dependOnClassesThat().resideInAnyPackage("..repository..", "..controller..")
            .orShould().dependOnClassesThat().haveSimpleName("TelemetryService")
            .because("the adapter reaches the business logic only through the telemetry port")
            .check(classes);
    }

    @When("the MQTT adapter is replaced by an in-memory adapter in tests")
    public void theMqttAdapterIsReplacedByAnInMemoryAdapter() {
        feed = new Feed() {
            @Override
            public void send(Message message) {
                inMemory.deliver(message);
            }

            @Override
            public void sendInvalid(String vehicleId) {
                // The in-memory adapter has no format to break, so its invalid input is an impossible battery.
                inMemory.deliver(new Message(vehicleId, now(), 150, true, LAT, LON, null, true));
            }
        };
    }

    @Then("the same business scenarios pass unchanged")
    public void theSameBusinessScenariosPassUnchanged() {
        aRegisteredBike("UVS-0042");
        aMessageReportsBatteryDockedAt(64, "Library");
        theBikeShowsBatteryAtTheTerminal(64, "Library");

        aMessageArrivesForABikeThatIsNotRegistered();
        itIsDiscardedAndCountedAsRejected();

        aMessageWithAnInvalidPayloadArrives();
        itIsDiscardedWithoutStoppingTheIngestion();

        theBikesLastTelemetryIsFrom(LocalTime.of(10, 0, 30));
        aMessageFromArrives(LocalTime.of(10, 0, 10));
        theBikeStateIsNotChanged();
    }

    // ---- helpers

    private MqttTestPublisher mqtt() {
        if (publisher == null) {
            MqttTelemetryAdapter adapter = mqttAdapter.getObject();
            awaitTrue(adapter::isSubscribed, "the MQTT adapter subscribed to the telemetry topic");
            publisher = new MqttTestPublisher(MosquittoTestContainer.url());
        }
        return publisher;
    }

    /** Milliseconds only, so the time read back from the database compares equal. */
    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MILLIS);
    }

    /** The given time on the latest day on which it is already more than a minute in the past (UTC). */
    private static Instant latestPast(LocalTime time) {
        Instant candidate = LocalDate.now(ZoneOffset.UTC).atTime(time).toInstant(ZoneOffset.UTC);
        return candidate.isAfter(Instant.now().minusSeconds(60)) ? candidate.minus(Duration.ofDays(1)) : candidate;
    }

    private String terminal(String name) {
        return terminalIds.computeIfAbsent(name, n -> {
            asOperator();
            api.send("POST", "/api/terminals",
                Map.of("name", n + " " + suffix + " " + terminalIds.size(), "docks", 12, "latitude", LAT, "longitude", LON));
            assertThat(api.status()).isEqualTo(201);
            return api.json().get("id").asString();
        });
    }

    private JsonNode bike() {
        asOperator();
        api.send("GET", "/api/bikes/" + bikeId, null);
        assertThat(api.status()).isEqualTo(200);
        return api.json();
    }

    private long discarded(String reason) {
        return counters().get("discarded").get(reason).asLong();
    }

    private JsonNode counters() {
        asOperator();
        api.send("GET", "/api/operator/telemetry", null);
        assertThat(api.status()).isEqualTo(200);
        return api.json();
    }

    private void awaitBike(Predicate<JsonNode> condition) {
        awaitTrue(() -> condition.test(bike()), "the bike state to reflect the telemetry");
    }

    private void awaitCounters(Predicate<JsonNode> condition) {
        awaitTrue(() -> condition.test(counters()), "the telemetry counters to change");
    }

    private static void awaitTrue(BooleanSupplier condition, String what) {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("timed out waiting for " + what);
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("interrupted waiting for " + what, e);
            }
        }
    }

    private void asOperator() {
        api.token(tokens.generateToken("operator@uvs.example", Role.OPERATOR));
    }
}
