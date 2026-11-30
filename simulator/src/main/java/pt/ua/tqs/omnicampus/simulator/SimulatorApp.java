package pt.ua.tqs.omnicampus.simulator;

import java.time.Clock;
import java.time.Duration;
import java.util.SplittableRandom;

/** Entry point of the simulator container. See {@link SimulatorConfig} for the environment variables. */
public final class SimulatorApp {

    private static final Duration CONNECT_RETRY = Duration.ofSeconds(2);

    private SimulatorApp() {
    }

    public static void main(String[] args) throws InterruptedException {
        SimulatorConfig config = SimulatorConfig.fromEnvironment(System.getenv());
        SplittableRandom random = config.seed() == null ? new SplittableRandom() : new SplittableRandom(config.seed());
        FleetSimulation simulation = FleetSimulation.create(config.fleet(), config.settings(), random);

        MqttTelemetryPublisher publisher = new MqttTelemetryPublisher(config.mqttUrl(), config.clientId(), config.topicPrefix());
        publisher.connect(CONNECT_RETRY);

        Simulator simulator = new Simulator(simulation, publisher, config.publishPeriod(), config.timeScale(), Clock.systemUTC());
        Runtime.getRuntime().addShutdownHook(new Thread(simulator::close, "simulator-shutdown"));
        simulator.start();
    }
}
