package pt.ua.tqs.omnicampus.simulator;

/** Where the simulator sends its messages: the MQTT broker in production, a list in tests. */
public interface TelemetryPublisher extends AutoCloseable {

    void publishTelemetry(TelemetryMessage message);

    void publishEvent(FaultEvent event);

    @Override
    void close();
}
