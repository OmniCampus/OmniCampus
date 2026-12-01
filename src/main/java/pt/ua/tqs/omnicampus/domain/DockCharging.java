package pt.ua.tqs.omnicampus.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * Charging of docked bikes (BR-10): docked bikes charge, and a dock whose bike's battery has not risen for a while
 * (60 minutes by default) while below 100 % is flagged as not charging. Only the time the battery last rose is kept,
 * not the history of readings.
 */
public final class DockCharging {

    public static final int FULL = 100;

    private DockCharging() {
    }

    /**
     * When the battery of a bike last rose, after a reading at {@code at}. The watch starts when the bike is docked,
     * and starts again whenever its battery rises or is full; a bike away from a terminal is not watched (null).
     *
     * @param previousTerminalId the terminal of the bike before the reading, null if it was away
     * @param previousBattery the battery before the reading, null if it never reported
     * @param previousRoseAt the time the battery last rose before the reading
     * @param terminalId the terminal of the reading, null if the bike is away
     * @param battery the battery of the reading
     */
    public static Instant batteryRoseAt(String previousTerminalId, Integer previousBattery, Instant previousRoseAt,
                                        String terminalId, int battery, Instant at) {
        if (terminalId == null) {
            return null;
        }
        boolean justDocked = !terminalId.equals(previousTerminalId);
        boolean rose = previousBattery == null || battery > previousBattery;
        if (justDocked || rose || battery >= FULL || previousRoseAt == null) {
            return at;
        }
        return previousRoseAt;
    }

    /**
     * Whether the dock of a bike is flagged as not charging at {@code now}: the bike is docked, below 100 %, and its
     * battery has not risen for at least {@code window}. The query {@code BikeRepository#findNotCharging} mirrors it.
     */
    public static boolean isNotCharging(boolean docked, Integer battery, Instant batteryRoseAt, Instant now,
                                        Duration window) {
        return docked && battery != null && battery < FULL && batteryRoseAt != null
            && !batteryRoseAt.isAfter(now.minus(window));
    }
}
