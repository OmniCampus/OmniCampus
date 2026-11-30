package pt.ua.tqs.omnicampus.simulator.bdd;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.SplittableRandom;

import org.eclipse.paho.client.mqttv3.MqttException;

import io.cucumber.java.After;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.simulator.FaultCode;
import pt.ua.tqs.omnicampus.simulator.FleetConfig;
import pt.ua.tqs.omnicampus.simulator.FleetSimulation;
import pt.ua.tqs.omnicampus.simulator.MosquittoBroker;
import pt.ua.tqs.omnicampus.simulator.MqttProbe;
import pt.ua.tqs.omnicampus.simulator.MqttTelemetryPublisher;
import pt.ua.tqs.omnicampus.simulator.SimulatedBike;
import pt.ua.tqs.omnicampus.simulator.SimulationSettings;
import pt.ua.tqs.omnicampus.simulator.Simulator;
import pt.ua.tqs.omnicampus.simulator.TerminalSpec;
import tools.jackson.databind.JsonNode;

/**
 * Steps of the SCRUM-80 scenarios. The telemetry and fault scenarios run the real simulator against a Mosquitto
 * broker and listen as the platform would; the battery scenario drives the simulation with simulated time.
 */
public class SimulatorSteps {

    private static final Instant NOW = Instant.parse("2026-11-26T10:00:00Z");
    private static final TerminalSpec LIBRARY = new TerminalSpec("library", "Library", 40.6300, -8.6600, 4, false);
    private static final TerminalSpec ENGINEERING = new TerminalSpec("engineering", "Engineering", 40.6390, -8.6600, 4, false);

    private Simulator simulator;
    private MqttProbe probe;
    private List<String> fleetIds;

    private FleetSimulation simulation;
    private SimulatedBike bike;
    private double batteryBefore;

    @After
    public void stop() throws MqttException {
        if (simulator != null) {
            simulator.close();
        }
        if (probe != null) {
            probe.close();
        }
    }

    private void runSimulator(FleetConfig fleet, SimulationSettings settings) throws Exception {
        String url = MosquittoBroker.url();
        probe = new MqttProbe(url, "fleet/+/telemetry", "fleet/+/events");
        MqttTelemetryPublisher publisher = new MqttTelemetryPublisher(url, "simulator-under-test", "fleet");
        publisher.connect(Duration.ofMillis(200));
        fleetIds = fleet.bikeIds();
        simulator = new Simulator(FleetSimulation.create(fleet, settings, new SplittableRandom(11)), publisher,
            Duration.ofSeconds(5), 1.0, Clock.systemUTC());
        simulator.start();
    }

    @Given("the simulator runs with a fleet of {int} bikes")
    public void theSimulatorRunsWithAFleetOf(int bikes) throws Exception {
        runSimulator(FleetConfig.defaultFleet().withBikes(bikes), SimulationSettings.defaults());
    }

    @When("{int} seconds elapse")
    public void secondsElapse(int seconds) throws InterruptedException {
        Thread.sleep(Duration.ofSeconds(seconds));
    }

    @Then("at least one message was published for each bike")
    public void atLeastOneMessageForEachBike() {
        List<String> senders = probe.on(topic -> topic.endsWith("/telemetry")).stream()
            .map(r -> r.payload().get("vehicleId").asString())
            .distinct()
            .toList();
        assertThat(senders).containsExactlyInAnyOrderElementsOf(fleetIds);
    }

    @And("each message has bike id, timestamp, battery, charging flag, position or terminal, and lock state")
    public void eachMessageHasTheContractFields() {
        assertThat(probe.on(topic -> topic.endsWith("/telemetry"))).allSatisfy(message -> {
            JsonNode payload = message.payload();
            String vehicleId = payload.get("vehicleId").asString();
            assertThat(message.topic()).isEqualTo("fleet/" + vehicleId + "/telemetry");
            assertThat(Instant.parse(payload.get("timestamp").asString())).isBeforeOrEqualTo(Instant.now());
            assertThat(payload.get("batteryPct").isInt()).isTrue();
            assertThat(payload.get("batteryPct").asInt()).isBetween(0, 100);
            assertThat(payload.get("charging").isBoolean()).isTrue();
            assertThat(payload.get("locked").isBoolean()).isTrue();
            boolean atTerminal = payload.get("terminalId").isString();
            boolean hasPosition = payload.get("lat").isNumber() && payload.get("lon").isNumber();
            assertThat(atTerminal || hasPosition).isTrue();
            // A bike at a terminal is locked; a bike away from one is riding.
            assertThat(payload.get("locked").asBoolean()).isEqualTo(atTerminal);
        });
    }

    @Given("a simulated bike that is moving")
    public void aSimulatedBikeThatIsMoving() {
        bike = SimulatedBike.ridingFrom("UVS-0001", 70, LIBRARY, ENGINEERING);
        SimulationSettings settings = SimulationSettings.defaults().withDeparturesPerHour(0).withFaultsPerHour(0);
        simulation = new FleetSimulation(List.of(LIBRARY, ENGINEERING), List.of(bike), settings, new SplittableRandom(3));
        batteryBefore = bike.battery();
    }

    @When("simulated time advances")
    public void simulatedTimeAdvances() {
        simulation.advance(Duration.ofMinutes(2), NOW);
    }

    @Then("its battery decreases")
    public void itsBatteryDecreases() {
        assertThat(bike.isDocked()).isFalse();
        assertThat(bike.battery()).isLessThan(batteryBefore);
    }

    @And("when it is docked at a terminal its battery increases until {int}%")
    public void whenDockedItsBatteryIncreasesUntil(int full) {
        // The ride from Library to Engineering (about 1 km at 15 km/h) ends within a few more minutes.
        simulation.advance(Duration.ofMinutes(3), NOW);
        assertThat(bike.terminal()).isEqualTo(ENGINEERING);
        double docked = bike.battery();

        simulation.advance(Duration.ofMinutes(10), NOW);
        assertThat(bike.battery()).isGreaterThan(docked);
        assertThat(bike.telemetry(NOW.toString()).charging()).isTrue();

        simulation.advance(Duration.ofHours(4), NOW);
        assertThat(bike.telemetry(NOW.toString()).batteryPct()).isEqualTo(full);
        assertThat(bike.telemetry(NOW.toString()).charging()).isFalse();
    }

    @Given("the simulator is configured with a fault probability")
    public void theSimulatorIsConfiguredWithAFaultProbability() throws Exception {
        // About one fault per bike every minute, so a 5-second step of 20 bikes almost always has one.
        runSimulator(FleetConfig.defaultFleet(), SimulationSettings.defaults().withFaultsPerHour(60));
    }

    @When("a fault occurs on a bike")
    public void aFaultOccursOnABike() throws InterruptedException {
        assertThat(probe.awaitMessage(r -> r.topic().endsWith("/events"), Duration.ofSeconds(30))).isTrue();
    }

    @Then("a fault event is published with a fault code")
    public void aFaultEventIsPublishedWithAFaultCode() {
        List<String> codes = List.of(FaultCode.values()).stream().map(Enum::name).toList();
        assertThat(probe.on(topic -> topic.endsWith("/events"))).isNotEmpty().allSatisfy(message -> {
            JsonNode payload = message.payload();
            assertThat(fleetIds).contains(payload.get("vehicleId").asString());
            assertThat(message.topic()).isEqualTo("fleet/" + payload.get("vehicleId").asString() + "/events");
            assertThat(payload.get("type").asString()).isEqualTo("FAULT");
            assertThat(payload.get("code").asString()).isIn(codes);
            assertThat(Instant.parse(payload.get("timestamp").asString())).isBeforeOrEqualTo(Instant.now());
        });
    }
}
