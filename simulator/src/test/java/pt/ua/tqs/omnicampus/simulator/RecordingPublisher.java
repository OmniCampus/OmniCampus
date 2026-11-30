package pt.ua.tqs.omnicampus.simulator;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** In-memory publisher for tests: keeps every message it receives. */
public class RecordingPublisher implements TelemetryPublisher {

    private final List<TelemetryMessage> telemetry = new CopyOnWriteArrayList<>();
    private final List<FaultEvent> events = new CopyOnWriteArrayList<>();
    private volatile boolean closed;

    @Override
    public void publishTelemetry(TelemetryMessage message) {
        telemetry.add(message);
    }

    @Override
    public void publishEvent(FaultEvent event) {
        events.add(event);
    }

    @Override
    public void close() {
        closed = true;
    }

    public List<TelemetryMessage> telemetry() {
        return telemetry;
    }

    public List<FaultEvent> events() {
        return events;
    }

    public boolean isClosed() {
        return closed;
    }
}
