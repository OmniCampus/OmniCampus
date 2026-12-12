package pt.ua.tqs.omnicampus.fleet.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A move of a bike from one terminal to another by the operator (SCRUM-74, BR-28): part of the bike's history. It is
 * in transit until {@code arrivedAt} is set.
 */
@Entity
@Table(name = "bike_relocations")
public class BikeRelocation {

    @Id
    private String id;

    @Column(name = "bike_id", nullable = false)
    private String bikeId;

    // Null for a bike that was not docked, such as one registered and never docked again.
    @Column(name = "from_terminal_id")
    private String fromTerminalId;

    @Column(name = "to_terminal_id", nullable = false)
    private String toTerminalId;

    @Column(name = "started_by", nullable = false)
    private String startedBy;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "arrived_at")
    private Instant arrivedAt;

    protected BikeRelocation() {
        // for JPA
    }

    private BikeRelocation(String id, String bikeId, String fromTerminalId, String toTerminalId, String startedBy,
                           Instant startedAt) {
        this.id = id;
        this.bikeId = bikeId;
        this.fromTerminalId = fromTerminalId;
        this.toTerminalId = toTerminalId;
        this.startedBy = startedBy;
        this.startedAt = startedAt;
    }

    public static BikeRelocation start(String id, String bikeId, String fromTerminalId, String toTerminalId,
                                       String startedBy, Instant at) {
        return new BikeRelocation(id, bikeId, fromTerminalId, toTerminalId, startedBy, at);
    }

    /** The operator confirmed the bike is docked at the target. */
    public void arrived(Instant at) {
        arrivedAt = at;
    }

    public String getId() {
        return id;
    }

    public String getBikeId() {
        return bikeId;
    }

    public String getFromTerminalId() {
        return fromTerminalId;
    }

    public String getToTerminalId() {
        return toTerminalId;
    }

    public String getStartedBy() {
        return startedBy;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getArrivedAt() {
        return arrivedAt;
    }
}
