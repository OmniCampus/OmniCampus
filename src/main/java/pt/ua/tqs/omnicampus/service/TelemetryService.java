package pt.ua.tqs.omnicampus.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.analytics.application.TelemetryLag;
import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.DockCharging;
import pt.ua.tqs.omnicampus.domain.FaultEvent;
import pt.ua.tqs.omnicampus.domain.TelemetryOutcome;
import pt.ua.tqs.omnicampus.domain.TelemetryReading;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.domain.VehicleFaultReported;
import pt.ua.tqs.omnicampus.dto.TelemetryStatsResponse;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.BikeTelemetryState;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;

/** Applies telemetry readings to the bikes' last known state and counts what it discards (SCRUM-81, BR-32). */
@Service
public class TelemetryService implements TelemetryPort {

    /** A reading further ahead than this is invalid: it would block every real reading after it. */
    static final Duration MAX_CLOCK_SKEW = Duration.ofMinutes(1);
    private static final Logger LOG = LoggerFactory.getLogger(TelemetryService.class);

    private final BikeRepository bikeRepository;
    private final TerminalRepository terminalRepository;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final TelemetryLag lag;
    private final Map<TelemetryOutcome, AtomicLong> counters = new EnumMap<>(TelemetryOutcome.class);

    public TelemetryService(BikeRepository bikeRepository, TerminalRepository terminalRepository,
                            ApplicationEventPublisher events, Clock clock, TelemetryLag lag) {
        this.bikeRepository = bikeRepository;
        this.terminalRepository = terminalRepository;
        this.events = events;
        this.clock = clock;
        this.lag = lag;
        for (TelemetryOutcome outcome : TelemetryOutcome.values()) {
            counters.put(outcome, new AtomicLong());
        }
    }

    @Override
    @Transactional
    public TelemetryOutcome accept(TelemetryReading reading) {
        TelemetryOutcome outcome = apply(reading);
        counters.get(outcome).incrementAndGet();
        LOG.debug("telemetry reading {}", outcome);
        return outcome;
    }

    private TelemetryOutcome apply(TelemetryReading reading) {
        // The database keeps microseconds; comparing at that precision keeps a repeated reading out of order.
        Instant at = reading.timestamp().truncatedTo(ChronoUnit.MICROS);
        if (at.isAfter(clock.instant().plus(MAX_CLOCK_SKEW))) {
            return TelemetryOutcome.INVALID;
        }
        Optional<BikeTelemetryState> bike = bikeRepository.findTelemetryStateByFrameNumber(
            Bike.normaliseFrameNumber(reading.frameNumber()));
        if (bike.isEmpty()) {
            return TelemetryOutcome.UNKNOWN_BIKE;
        }
        Terminal terminal = null;
        if (reading.terminalId() != null) {
            Optional<Terminal> found = terminalRepository.findById(reading.terminalId());
            if (found.isEmpty()) {
                return TelemetryOutcome.INVALID;
            }
            terminal = found.get();
        }
        BikeTelemetryState before = bike.get();
        // Paho delivers the messages of one client one at a time, so the state read above is the latest one.
        Instant batteryRoseAt = DockCharging.batteryRoseAt(before.terminalId(), before.batteryPct(),
            before.batteryRoseAt(), reading.terminalId(), reading.batteryPct(), at);
        int updated = bikeRepository.applyTelemetry(before.id(), reading.batteryPct(), reading.charging(),
            reading.latitude(), reading.longitude(), reading.locked(), storedTerminal(before, terminal), at, batteryRoseAt);
        if (updated != 1) {
            return TelemetryOutcome.OUT_OF_ORDER;
        }
        // SLO5: how long after the reading was taken the bike's state was updated (SCRUM-85).
        lag.record(reading.timestamp());
        return TelemetryOutcome.APPLIED;
    }

    /**
     * The terminal at which the bike stays docked after this reading. The platform's lifecycle wins for an in-use bike
     * (its dock is free) and for a reserved bike (its holder picks it up at the reserved terminal): the simulator
     * does not know when a ride started or a bike was reserved, so its terminalId cannot re-dock or move those bikes.
     */
    private Terminal storedTerminal(BikeTelemetryState before, Terminal readingTerminal) {
        if (before.state() == BikeState.IN_USE) {
            return null;
        }
        if (before.state() == BikeState.RESERVED) {
            return before.terminalId() == null ? null
                : terminalRepository.findById(before.terminalId()).orElse(null);
        }
        return readingTerminal;
    }

    /**
     * A fault of a bike (SCRUM-82): the maintenance module opens a ticket for it, unless one of the same code is still
     * open (BR-29). The fault is not a reading, so it does not change the bike's last known state.
     */
    @Override
    @Transactional
    public TelemetryOutcome acceptFault(FaultEvent event) {
        Optional<BikeTelemetryState> bike = bikeRepository.findTelemetryStateByFrameNumber(
            Bike.normaliseFrameNumber(event.frameNumber()));
        if (bike.isEmpty()) {
            LOG.debug("fault {} of an unregistered bike discarded", event.code());
            return TelemetryOutcome.UNKNOWN_BIKE;
        }
        events.publishEvent(new VehicleFaultReported(bike.get().id(), event.code()));
        LOG.info("fault {} of bike {}", event.code(), bike.get().id());
        return TelemetryOutcome.APPLIED;
    }

    @Override
    public void rejectInvalid(String reason) {
        counters.get(TelemetryOutcome.INVALID).incrementAndGet();
        LOG.debug("invalid telemetry message: {}", reason);
    }

    /** Readings applied and discarded since start-up, on this instance. */
    public TelemetryStatsResponse stats() {
        Map<TelemetryOutcome, Long> discarded = new EnumMap<>(TelemetryOutcome.class);
        for (TelemetryOutcome outcome : TelemetryOutcome.values()) {
            if (outcome != TelemetryOutcome.APPLIED) {
                discarded.put(outcome, counters.get(outcome).get());
            }
        }
        return new TelemetryStatsResponse(counters.get(TelemetryOutcome.APPLIED).get(), discarded);
    }
}
