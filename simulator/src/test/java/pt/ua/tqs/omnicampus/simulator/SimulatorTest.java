package pt.ua.tqs.omnicampus.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicInteger;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SimulatorTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-26T10:00:00Z"), ZoneOffset.UTC);
    private static final TerminalSpec LIBRARY = new TerminalSpec("library", "Library", 40.63, -8.66, 4, false);

    @Test
    @DisplayName("Each tick publishes the faults and one telemetry message per bike, stamped with the real time")
    void testTickPublishes() {
        var sim = new FleetSimulation(List.of(LIBRARY),
            List.of(SimulatedBike.dockedAt("UVS-0001", 50, LIBRARY), SimulatedBike.dockedAt("UVS-0002", 60, LIBRARY)),
            SimulationSettings.defaults().withFaultsPerHour(1_000_000), new SplittableRandom(1));
        var publisher = new RecordingPublisher();
        var simulator = new Simulator(sim, publisher, Duration.ofSeconds(5), 1.0, CLOCK);

        simulator.tick();

        assertThat(publisher.telemetry()).extracting(TelemetryMessage::vehicleId).containsExactly("UVS-0001", "UVS-0002");
        assertThat(publisher.telemetry()).extracting(TelemetryMessage::timestamp).containsOnly("2026-11-26T10:00:00Z");
        assertThat(publisher.events()).extracting(FaultEvent::vehicleId).contains("UVS-0001", "UVS-0002");
    }

    @Test
    @DisplayName("The time scale speeds up simulated time: 5 s at scale 60 is 5 simulated minutes")
    void testTimeScale() {
        var sim = new FleetSimulation(List.of(LIBRARY), List.of(SimulatedBike.dockedAt("UVS-0001", 50, LIBRARY)),
            SimulationSettings.defaults().withFaultsPerHour(0), new SplittableRandom(1));
        var simulator = new Simulator(sim, new RecordingPublisher(), Duration.ofSeconds(5), 60, CLOCK);

        simulator.tick();

        assertThat(simulator.simulatedStep()).isEqualTo(Duration.ofMinutes(5));
        assertThat(sim.bikes().getFirst().battery()).isCloseTo(52.5, within(1e-9));
    }

    @Test
    @DisplayName("Once started it keeps publishing, also after a failed step, and closing stops it and the publisher")
    void testStartAndClose() throws InterruptedException {
        var sim = FleetSimulation.create(FleetConfig.defaultFleet().withBikes(3), SimulationSettings.defaults(),
            new SplittableRandom(2));
        var calls = new AtomicInteger();
        var publisher = new RecordingPublisher() {
            @Override
            public void publishTelemetry(TelemetryMessage message) {
                if (calls.incrementAndGet() == 1) {
                    throw new IllegalStateException("broker hiccup");
                }
                super.publishTelemetry(message);
            }
        };
        var simulator = new Simulator(sim, publisher, Duration.ofMillis(20), 1.0, Clock.systemUTC());

        simulator.start();
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (publisher.telemetry().size() < 9 && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        simulator.close();
        int published = publisher.telemetry().size();
        Thread.sleep(100);

        assertThat(published).isGreaterThanOrEqualTo(9);
        assertThat(publisher.telemetry()).hasSize(published);
        assertThat(publisher.isClosed()).isTrue();
    }

    @Test
    @DisplayName("The period and the time scale must be positive")
    void testValidation() {
        var sim = new FleetSimulation(List.of(LIBRARY), List.of(), SimulationSettings.defaults(), new SplittableRandom());
        var publisher = new RecordingPublisher();

        assertThatThrownBy(() -> new Simulator(sim, publisher, Duration.ZERO, 1, CLOCK)).hasMessageContaining("period");
        assertThatThrownBy(() -> new Simulator(sim, publisher, Duration.ofSeconds(1), 0, CLOCK)).hasMessageContaining("scale");
        assertThatThrownBy(() -> new Simulator(sim, publisher, Duration.ofSeconds(1), Double.NaN, CLOCK))
            .hasMessageContaining("scale");
    }

    @ParameterizedTest(name = "{0} accepted: {1}")
    @CsvSource({"3600, true", "3601, false"})
    @DisplayName("The time scale stops at 3600, an hour per second, so that a step never takes longer than the period")
    void testTimeScaleLimit(double timeScale, boolean accepted) {
        var sim = new FleetSimulation(List.of(LIBRARY), List.of(), SimulationSettings.defaults(), new SplittableRandom());
        ThrowingCallable create = () -> new Simulator(sim, new RecordingPublisher(), Duration.ofSeconds(5), timeScale, CLOCK)
            .close();

        if (accepted) {
            assertThatCode(create).doesNotThrowAnyException();
        } else {
            assertThatThrownBy(create).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("3600");
        }
    }

    @Test
    @DisplayName("A period under a millisecond is scheduled as it is, not rounded to zero")
    void testShortPeriod() {
        var sim = new FleetSimulation(List.of(LIBRARY), List.of(), SimulationSettings.defaults(), new SplittableRandom());
        try (var simulator = new Simulator(sim, new RecordingPublisher(), Duration.ofNanos(500_000), 1, CLOCK)) {
            assertThatCode(simulator::start).doesNotThrowAnyException();
        }
    }
}
