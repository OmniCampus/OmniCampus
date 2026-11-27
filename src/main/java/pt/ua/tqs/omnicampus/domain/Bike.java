package pt.ua.tqs.omnicampus.domain;

import java.util.Locale;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "bikes")
public class Bike {

    /** The state and pool of a bike offered for short use (BR-04), shared with the availability query. */
    public static final BikeState OFFERED_STATE = BikeState.AVAILABLE;
    public static final BikeUsage OFFERED_USAGE = BikeUsage.SHORT;

    @Id
    private String id;

    @Column(name = "frame_number", nullable = false)
    private String frameNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BikeType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "bike_usage", nullable = false)
    private BikeUsage usage;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BikeState state;

    // The terminal where the bike is docked; empty while it is ridden or in transit.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "terminal_id")
    private Terminal terminal;

    // Optimistic locking for concurrent state changes (reservations, rides).
    @Version
    private long version;

    protected Bike() {
    }

    private Bike(String id, String frameNumber, BikeType type, BikeUsage usage, Terminal terminal) {
        this.id = id;
        this.frameNumber = frameNumber;
        this.type = type;
        this.usage = usage;
        this.terminal = terminal;
        this.state = BikeState.MAINTENANCE;
    }

    /** A new bike starts in MAINTENANCE and is offered only after it is activated (BR-26). */
    public static Bike register(String id, String frameNumber, BikeType type, BikeUsage usage, Terminal terminal) {
        return new Bike(id, normaliseFrameNumber(frameNumber), type, usage, terminal);
    }

    /** Frame numbers are compared without case or surrounding spaces (BR-27). */
    public static String normaliseFrameNumber(String frameNumber) {
        return frameNumber.trim().toUpperCase(Locale.ROOT);
    }

    /**
     * Whether the bike is offered for a short reservation or ride (BR-04): it is AVAILABLE and belongs to the
     * short-reservation pool, so it is not held for rental plans. The battery threshold and fresh telemetry
     * (SCRUM-50, SCRUM-81) and the bike types allowed per user group (SCRUM-84) are added with those stories.
     */
    public boolean isAvailableForShortUse() {
        return state == OFFERED_STATE && usage == OFFERED_USAGE;
    }

    public String getId() {
        return id;
    }

    public String getFrameNumber() {
        return frameNumber;
    }

    public BikeType getType() {
        return type;
    }

    public BikeUsage getUsage() {
        return usage;
    }

    public BikeState getState() {
        return state;
    }

    public Terminal getTerminal() {
        return terminal;
    }
}
