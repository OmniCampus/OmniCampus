package pt.ua.tqs.omnicampus.domain;

/** What happened to a telemetry reading (BR-32): applied, or discarded for one of three reasons. */
public enum TelemetryOutcome {
    APPLIED,
    UNKNOWN_BIKE,
    INVALID,
    OUT_OF_ORDER
}
