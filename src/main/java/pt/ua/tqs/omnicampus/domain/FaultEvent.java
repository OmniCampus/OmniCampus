package pt.ua.tqs.omnicampus.domain;

import java.time.Instant;
import java.util.Locale;

/**
 * A fault the fleet reported for a bike (SCRUM-82), from {@code fleet/{vehicleId}/events}. The bike is identified by
 * its frame number and the code is kept in upper case, as the fleet sends it; a code the platform does not know is
 * still a fault (BR-29). Events without a bike, a time or a code cannot be built, so every adapter discards them the
 * same way.
 */
public record FaultEvent(String frameNumber, Instant timestamp, String code) {

    public FaultEvent {
        if (frameNumber == null || frameNumber.isBlank()) {
            throw new IllegalArgumentException("the bike id is missing");
        }
        if (timestamp == null) {
            throw new IllegalArgumentException("the timestamp is missing");
        }
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("the fault code is missing");
        }
        code = code.trim().toUpperCase(Locale.ROOT);
    }
}
