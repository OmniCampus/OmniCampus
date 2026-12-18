package pt.ua.tqs.omnicampus.domain;

import java.time.Instant;
import java.util.Locale;

import org.hibernate.annotations.DynamicUpdate;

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
// Saves write only the changed columns, so a reservation never overwrites fresher telemetry (SCRUM-81).
@DynamicUpdate
public class Bike {

    /** The state and pool of a bike offered for short use (BR-04), shared with the availability query. */
    public static final BikeState OFFERED_STATE = BikeState.AVAILABLE;
    public static final BikeUsage OFFERED_USAGE = BikeUsage.SHORT;

    /** The answer to any request for a bike that cannot be taken, also when another user just took it (BR-08). */
    public static final String NOT_AVAILABLE = "bike is no longer available";

    public static final String RETIRED = "bike is retired";
    public static final String OPEN_TICKET = "bike has an open ticket";
    public static final String NOT_INSPECTED = "the returned bike was not inspected yet";
    public static final String NO_OPEN_TICKET = "bike has no open ticket";
    public static final String NOT_RELOCATABLE = "only AVAILABLE or MAINTENANCE bikes can be relocated";
    public static final String IN_TRANSIT = "the bike is in transit";
    public static final String ALREADY_IN_TRANSIT = "the bike is already in transit";
    public static final String NOT_IN_TRANSIT = "the bike is not in transit";
    public static final String ALREADY_THERE = "the bike is already at that terminal";

    /** The answer when a bike that is otherwise free reports less battery than the threshold (BR-04, SCRUM-50). */
    public static final String BATTERY_TOO_LOW = "battery too low";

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

    // The terminal the operator is moving the bike to (SCRUM-74); empty unless the bike is in transit.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "relocating_to_terminal_id")
    private Terminal relocatingTo;

    // Optimistic locking for concurrent state changes (reservations, rides).
    @Version
    private long version;

    // Last known telemetry (SCRUM-81); written only by BikeRepository.applyTelemetry, which does not bump the version.
    @Column(name = "battery_pct")
    private Integer batteryPct;

    @Column(nullable = false)
    private boolean charging;

    private Double latitude;

    private Double longitude;

    @Column(nullable = false)
    private boolean locked = true;

    @Column(name = "last_telemetry_at")
    private Instant lastTelemetryAt;

    // Tickets of this bike still open (SCRUM-76): while any is, the bike stays out of service (BR-26).
    @Column(name = "open_tickets", nullable = false)
    private int openTickets;

    // When the battery last rose while docked (SCRUM-49, BR-10); written with the telemetry.
    @Column(name = "battery_rose_at")
    private Instant batteryRoseAt;

    // Returned at the end of a plan and not inspected yet (SCRUM-60): the plan's deposit is held until it is.
    @Column(name = "awaiting_inspection", nullable = false)
    private boolean awaitingInspection;

    protected Bike() {
    }

    private Bike(String id, String frameNumber, BikeType type, BikeUsage usage, Terminal terminal) {
        this.id = id;
        this.frameNumber = frameNumber;
        this.type = type;
        this.usage = usage;
        this.terminal = terminal;
        this.state = BikeState.MAINTENANCE;
        // Until its first telemetry, the bike is where it was registered.
        this.latitude = terminal.getLatitude();
        this.longitude = terminal.getLongitude();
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
     * Whether the bike is offered for a short reservation or ride (BR-04): it is AVAILABLE, belongs to the
     * short-reservation pool (so it is not held for rental plans), its last telemetry is fresh and its battery is at
     * or above the threshold (SCRUM-50). Whether its type is allowed for the user's group is checked by the policy
     * module (SCRUM-84).
     */
    public boolean isAvailableForShortUse(AvailabilityCriteria criteria) {
        return isFreeWithFreshTelemetry(criteria) && criteria.hasBattery(batteryPct);
    }

    /**
     * Holds the bike for a short reservation (SCRUM-45): it must be available for short use (BR-04). A bike that is
     * free but whose battery dropped below the threshold since it was listed gets its own message. The state change
     * goes through the entity, so the version check rejects the second of two concurrent reservations (BR-08).
     */
    public void reserve(AvailabilityCriteria criteria) {
        if (!isFreeWithFreshTelemetry(criteria)) {
            throw new BusinessRuleViolationException(NOT_AVAILABLE);
        }
        if (!criteria.hasBattery(batteryPct)) {
            throw new BusinessRuleViolationException(BATTERY_TOO_LOW);
        }
        state = BikeState.RESERVED;
    }

    /**
     * Takes the bike for an immediate ride (SCRUM-46): it must be available for short use (BR-04), as for a
     * reservation. The bike leaves its dock; telemetry reports where it is from then on.
     */
    public void startRide(AvailabilityCriteria criteria) {
        reserve(criteria);
        leaveDock();
    }

    /**
     * Starts the ride of a reservation on this bike (SCRUM-46), or of its plan holder (SCRUM-51): the bike must be
     * RESERVED for them.
     */
    public void startReservedRide() {
        if (state != BikeState.RESERVED) {
            throw new BusinessRuleViolationException(NOT_AVAILABLE);
        }
        // A held bike with an open ticket stays out of service until it is repaired, even for its user (BR-26).
        if (openTickets > 0) {
            throw new BusinessRuleViolationException(OPEN_TICKET);
        }
        leaveDock();
    }

    /**
     * Docks the bike at the end of a ride (SCRUM-47): it is AVAILABLE again at that terminal, RESERVED again if it is a
     * plan bike (SCRUM-51), or in MAINTENANCE if a ticket was opened during the ride (SCRUM-76). The terminal was
     * checked for a free dock before (BR-05).
     */
    public void dock(Terminal at) {
        if (state != BikeState.IN_USE) {
            throw new IllegalStateException("only a bike in use is docked at the end of a ride");
        }
        if (openTickets > 0) {
            state = BikeState.MAINTENANCE;
        } else {
            // A plan bike docked by its holder stays held for them (BR-13).
            state = usage == BikeUsage.PLAN ? BikeState.RESERVED : BikeState.AVAILABLE;
        }
        terminal = at;
    }

    /**
     * Releases a bike whose reservation was cancelled or expired (SCRUM-48, BR-09): it is AVAILABLE again, or in
     * MAINTENANCE if a ticket was opened while it was reserved (BR-26).
     */
    public void release() {
        if (state != BikeState.RESERVED) {
            throw new IllegalStateException("only a reserved bike is released");
        }
        state = openTickets > 0 ? BikeState.MAINTENANCE : BikeState.AVAILABLE;
    }

    /** Holds a free plan bike for a new plan (SCRUM-51, BR-13): it is RESERVED for the holder, docked or not. */
    public void holdForPlan() {
        if (usage != BikeUsage.PLAN || state != BikeState.AVAILABLE || isInTransit()) {
            throw new BusinessRuleViolationException(NOT_AVAILABLE);
        }
        state = BikeState.RESERVED;
    }

    /** Releases a plan bike held for an offer that was declined or expired, so the next applicant can get it (BR-18). */
    public void releasePlanHold() {
        requireState(BikeState.AVAILABLE, BikeState.RESERVED);
        state = releasedState();
    }

    /**
     * BR-14: the plan holding this bike expired unpaid, so the bike is free again for the next plan or the waiting
     * list. A bike docked by its holder stays docked; only the hold is released.
     */
    public void releaseFromPlan() {
        requireState(BikeState.AVAILABLE, BikeState.RESERVED);
        state = releasedState();
    }

    /** A released hold returns the bike to service only when it has no open ticket (BR-26). */
    private BikeState releasedState() {
        return openTickets > 0 ? BikeState.MAINTENANCE : BikeState.AVAILABLE;
    }

    /**
     * The holder ended the plan with this bike docked (SCRUM-53): it waits in MAINTENANCE for the operator's inspection
     * before it goes back to plans or to short reservations, and stays at its terminal.
     */
    public void returnFromPlan() {
        requireState(BikeState.MAINTENANCE, BikeState.RESERVED);
        state = BikeState.MAINTENANCE;
        awaitingInspection = true;
    }

    /** The operator inspected the returned bike (SCRUM-60): it can go back into service. */
    public void inspected() {
        awaitingInspection = false;
    }

    /**
     * The operator puts a bike in MAINTENANCE back into service (SCRUM-72): only with no open ticket (BR-26) and, if it
     * came back from a plan, after its inspection, which settles the deposit (SCRUM-60, BR-22).
     */
    public void activate() {
        requireDocked();
        requireState(BikeState.AVAILABLE, BikeState.MAINTENANCE);
        if (openTickets > 0) {
            throw new BusinessRuleViolationException(OPEN_TICKET);
        }
        if (awaitingInspection) {
            throw new BusinessRuleViolationException(NOT_INSPECTED);
        }
        state = BikeState.AVAILABLE;
    }

    /** The operator takes an AVAILABLE bike out of service, into MAINTENANCE (SCRUM-72). */
    public void deactivate() {
        requireDocked();
        requireState(BikeState.MAINTENANCE, BikeState.AVAILABLE);
        state = BikeState.MAINTENANCE;
    }

    /**
     * The operator retires a bike for good (SCRUM-72, BR-26): only when it is AVAILABLE or in MAINTENANCE, so never
     * while in use or reserved. It leaves its dock and never returns to service.
     */
    public void retire() {
        requireDocked();
        requireState(BikeState.RETIRED, BikeState.AVAILABLE, BikeState.MAINTENANCE);
        state = BikeState.RETIRED;
        terminal = null;
    }

    /**
     * The operator moves the bike to another terminal (SCRUM-74, BR-28): only an AVAILABLE bike or one in MAINTENANCE.
     * It keeps its state and leaves its dock; while in transit it is not offered (BR-04) nor held for a plan. Whether
     * the target has a free dock (BR-05) is checked by the caller, which holds the terminal locked.
     */
    public void startRelocation(Terminal to) {
        checkRelocatable(to.getId());
        relocatingTo = to;
        terminal = null;
    }

    /** Whether the bike can be moved to the terminal (BR-28), checked before the terminal is locked for its dock. */
    public void checkRelocatable(String toTerminalId) {
        if (isInTransit()) {
            throw new BusinessRuleViolationException(ALREADY_IN_TRANSIT);
        }
        if (state != BikeState.AVAILABLE && state != BikeState.MAINTENANCE) {
            throw new BusinessRuleViolationException(NOT_RELOCATABLE);
        }
        if (terminal != null && terminal.getId().equals(toTerminalId)) {
            throw new BusinessRuleViolationException(ALREADY_THERE);
        }
    }

    /** The operator confirms the bike arrived (SCRUM-74): it is docked at the target and offered again if free. */
    public void confirmArrival() {
        if (!isInTransit()) {
            throw new BusinessRuleViolationException(NOT_IN_TRANSIT);
        }
        terminal = relocatingTo;
        relocatingTo = null;
    }

    public boolean isInTransit() {
        return relocatingTo != null;
    }

    private void requireDocked() {
        if (isInTransit()) {
            throw new BusinessRuleViolationException(IN_TRANSIT);
        }
    }

    private void requireState(BikeState target, BikeState... allowed) {
        for (BikeState each : allowed) {
            if (state == each) {
                return;
            }
        }
        throw new BusinessRuleViolationException("cannot move a bike from " + state + " to " + target);
    }

    /**
     * A maintenance ticket was opened for the bike (SCRUM-76, BR-26): an AVAILABLE bike leaves service at once; a
     * bike in use or reserved leaves it when its ride ends; a retired bike gets no ticket.
     */
    public void ticketOpened() {
        if (state == BikeState.RETIRED) {
            throw new BusinessRuleViolationException(RETIRED);
        }
        openTickets++;
        if (state == BikeState.AVAILABLE) {
            state = BikeState.MAINTENANCE;
        }
    }

    /**
     * A maintenance ticket of the bike was closed (SCRUM-78, BR-31): with no other ticket open, a bike in MAINTENANCE
     * goes back into service, whatever put it there, unless its return still waits for the inspection (SCRUM-60); a bike
     * in use or reserved keeps its state.
     */
    public void ticketClosed() {
        if (openTickets <= 0) {
            throw new BusinessRuleViolationException(NO_OPEN_TICKET);
        }
        openTickets--;
        if (openTickets == 0 && state == BikeState.MAINTENANCE && !awaitingInspection) {
            state = BikeState.AVAILABLE;
        }
    }

    private void leaveDock() {
        state = BikeState.IN_USE;
        terminal = null;
    }

    private boolean isFreeWithFreshTelemetry(AvailabilityCriteria criteria) {
        return state == OFFERED_STATE && usage == OFFERED_USAGE && !isInTransit()
            && criteria.isFresh(lastTelemetryAt);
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

    public Integer getBatteryPct() {
        return batteryPct;
    }

    public boolean isCharging() {
        return charging;
    }

    public Double getLatitude() {
        return latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public boolean isLocked() {
        return locked;
    }

    public Instant getLastTelemetryAt() {
        return lastTelemetryAt;
    }

    public int getOpenTickets() {
        return openTickets;
    }

    public Instant getBatteryRoseAt() {
        return batteryRoseAt;
    }
}
