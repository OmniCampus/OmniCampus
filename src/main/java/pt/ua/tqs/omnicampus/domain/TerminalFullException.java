package pt.ua.tqs.omnicampus.domain;

import java.util.List;

/** A bike cannot be docked at a terminal without a free dock (BR-05); the nearest terminals with one are offered. */
public class TerminalFullException extends BusinessRuleViolationException {

    public static final String TERMINAL_FULL = "terminal is full";
    private static final long serialVersionUID = 1L;

    // Rendered in the response and never serialized with the exception.
    private final transient List<NearbyTerminal> nearest;

    public TerminalFullException(List<NearbyTerminal> nearest) {
        super(TERMINAL_FULL);
        this.nearest = List.copyOf(nearest);
    }

    public List<NearbyTerminal> getNearest() {
        return nearest;
    }
}
