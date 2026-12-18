package pt.ua.tqs.omnicampus.simulator;

import java.lang.System.Logger.Level;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Runs the simulation in real time: every period it advances the fleet by {@code period x timeScale} of simulated
 * time and publishes the faults that occurred and one telemetry message per bike, stamped with the real time
 * (the platform checks that telemetry is fresh, BR-04).
 */
public final class Simulator implements AutoCloseable {

    /** An hour per second. A faster run would need more time to compute a step than the period gives it. */
    static final double MAX_TIME_SCALE = 3_600;
    private static final System.Logger LOG = System.getLogger(Simulator.class.getName());

    private final FleetSimulation simulation;
    private final TelemetryPublisher publisher;
    private final Duration period;
    private final Duration simulatedStep;
    private final Clock clock;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "simulator");
        thread.setDaemon(false);
        return thread;
    });

    public Simulator(FleetSimulation simulation, TelemetryPublisher publisher, Duration period, double timeScale, Clock clock) {
        if (!period.isPositive()) {
            throw new IllegalArgumentException("the publish period must be positive");
        }
        if (!(timeScale > 0 && timeScale <= MAX_TIME_SCALE)) {
            throw new IllegalArgumentException("the time scale must be a positive number, at most 3600");
        }
        this.simulation = simulation;
        this.publisher = publisher;
        this.period = period;
        this.simulatedStep = Duration.ofNanos(Math.round(period.toNanos() * timeScale));
        this.clock = clock;
    }

    public void start() {
        scheduler.scheduleAtFixedRate(this::tickSafely, 0, period.toNanos(), TimeUnit.NANOSECONDS);
        LOG.log(Level.INFO, "simulating {0} bikes at {1} terminals, publishing every {2}",
            simulation.bikes().size(), simulation.terminals().size(), period);
    }

    /** One step: advance the fleet, then publish its faults and its telemetry. */
    public void tick() {
        Instant now = clock.instant();
        simulation.advance(simulatedStep, now).forEach(publisher::publishEvent);
        simulation.telemetry(now).forEach(publisher::publishTelemetry);
    }

    private void tickSafely() {
        try {
            tick();
        } catch (RuntimeException e) {
            // An exception would cancel the scheduled task, so it is logged and the next tick runs as usual.
            LOG.log(Level.WARNING, "simulation step failed", e);
        }
    }

    Duration simulatedStep() {
        return simulatedStep;
    }

    @Override
    public void close() {
        scheduler.shutdownNow();
        try {
            if (!scheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                LOG.log(Level.WARNING, "the simulation did not stop within 5 seconds");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        publisher.close();
    }
}
