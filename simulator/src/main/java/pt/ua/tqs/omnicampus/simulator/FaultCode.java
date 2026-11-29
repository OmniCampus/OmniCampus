package pt.ua.tqs.omnicampus.simulator;

/** Fault codes reported by the bikes; BRAKE and LOCK are safety faults (HIGH severity tickets, BR-29). */
public enum FaultCode {
    BRAKE,
    LOCK,
    BATTERY,
    MOTOR
}
