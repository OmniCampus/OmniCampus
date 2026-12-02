package pt.ua.tqs.omnicampus.domain;

/**
 * What a user finds at a terminal (US-02): a bike to take and a dock to return it to. The map shows this state with
 * words, never with colour alone.
 */
public enum TerminalAvailability {
    AVAILABLE, EMPTY, FULL;

    /**
     * A terminal without a free dock is full, whatever is docked there: nobody can return a bike. A terminal holding
     * more bikes than its docks reads a negative free-dock count and is still full. Otherwise a terminal without a bike
     * on offer (BR-04) is empty.
     */
    public static TerminalAvailability of(long availableBikes, int freeDocks) {
        if (freeDocks <= 0) {
            return FULL;
        }
        return availableBikes == 0 ? EMPTY : AVAILABLE;
    }
}
