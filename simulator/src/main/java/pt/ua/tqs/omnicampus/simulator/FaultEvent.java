package pt.ua.tqs.omnicampus.simulator;

/** Payload of {@code fleet/{vehicleId}/events} (architecture proposal, 2.3). The type is always {@code FAULT}. */
public record FaultEvent(String vehicleId, String timestamp, String type, FaultCode code) {

    public static final String FAULT = "FAULT";

    public static FaultEvent fault(String vehicleId, String timestamp, FaultCode code) {
        return new FaultEvent(vehicleId, timestamp, FAULT, code);
    }
}
