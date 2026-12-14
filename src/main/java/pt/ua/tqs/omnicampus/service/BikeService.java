package pt.ua.tqs.omnicampus.service;

import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.PlanBikeFreed;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.dto.BikeRequest;
import pt.ua.tqs.omnicampus.dto.BikeResponse;
import pt.ua.tqs.omnicampus.dto.NotChargingDockResponse;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;

@Service
public class BikeService {

    static final String DUPLICATE_FRAME = "frame number already in use";
    public static final String CHANGED = "bike was changed by another request, try again";
    private static final String FRAME_INDEX = "uq_bikes_frame_number";

    private final BikeRepository bikeRepository;
    private final TerminalRepository terminalRepository;
    private final ChargingRules charging;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    public BikeService(BikeRepository bikeRepository, TerminalRepository terminalRepository, ChargingRules charging,
                       Clock clock, ApplicationEventPublisher events) {
        this.bikeRepository = bikeRepository;
        this.terminalRepository = terminalRepository;
        this.charging = charging;
        this.clock = clock;
        this.events = events;
    }

    /** Registers a bike docked at a terminal (BR-05, BR-26, BR-27). */
    @Transactional
    public BikeResponse register(BikeRequest request) {
        String frameNumber = Bike.normaliseFrameNumber(request.frameNumber());
        if (bikeRepository.existsByFrameNumberIgnoreCase(frameNumber)) {
            throw new BusinessRuleViolationException(DUPLICATE_FRAME);
        }

        // The lock serialises registrations at the same terminal, so the capacity check cannot be raced.
        Terminal terminal = terminalRepository.findByIdForUpdate(request.terminalId())
            .orElseThrow(() -> new ResourceNotFoundException("terminal not found"));
        if (!terminal.isActive()) {
            throw new BusinessRuleViolationException("terminal is not active");
        }
        // Every bike docked here takes a dock, whatever its state: a bike in MAINTENANCE still sits in it, and a
        // bike leaves its dock (terminal cleared) when a ride starts or it is retired (SCRUM-72).
        if (bikeRepository.countDocksTaken(terminal.getId()) >= terminal.getDocks()) {
            throw new BusinessRuleViolationException("terminal is full");
        }

        Bike bike = Bike.register(UUID.randomUUID().toString(), frameNumber, request.type(), request.usage(), terminal);
        try {
            return BikeResponse.of(bikeRepository.saveAndFlush(bike));
        } catch (DataIntegrityViolationException e) {
            String cause = NestedExceptionUtils.getMostSpecificCause(e).getMessage();
            if (cause == null || !cause.contains(FRAME_INDEX)) {
                throw e;
            }
            // Lost a race against a concurrent registration of the same frame number.
            throw new BusinessRuleViolationException(DUPLICATE_FRAME);
        }
    }

    /** The docks flagged as not charging (BR-10), the longest flat battery first. */
    @Transactional(readOnly = true)
    public List<NotChargingDockResponse> notChargingDocks() {
        return bikeRepository.findNotCharging(clock.instant().minus(charging.notChargingAfter())).stream()
            .map(NotChargingDockResponse::of)
            .toList();
    }

    /**
     * Records a maintenance ticket opened for the bike (SCRUM-76): the bike leaves service now, or when its ride ends.
     * A concurrent change of the bike, such as its ride ending, is refused to be retried.
     */
    @Transactional
    public BikeResponse ticketOpened(String id) {
        return change(id, Bike::ticketOpened);
    }

    /** Records that a ticket of the bike was closed (SCRUM-78): it goes back into service if no other is open. */
    @Transactional
    public BikeResponse ticketClosed(String id) {
        return change(id, Bike::ticketClosed);
    }

    /** Whether the bike is retired, and so never returns to service (SCRUM-72, BR-26). */
    @Transactional(readOnly = true)
    public boolean isRetired(String id) {
        return bikeRepository.findById(id).map(bike -> bike.getState() == BikeState.RETIRED).orElse(false);
    }

    /** The frame numbers of these bikes by id, for the lists of other modules: people know a bike by its frame. */
    @Transactional(readOnly = true)
    public Map<String, String> frameNumbers(Collection<String> ids) {
        return bikeRepository.findAllById(ids).stream().collect(Collectors.toMap(Bike::getId, Bike::getFrameNumber));
    }

    /** Holds a free plan bike of this type for a new plan, if there is one (SCRUM-51, BR-13). */
    @Transactional
    public Optional<BikeResponse> holdFreePlanBike(BikeType type) {
        return bikeRepository.findFreePlanBikeForUpdate(type.name()).map(bike -> {
            bike.holdForPlan();
            return BikeResponse.of(bikeRepository.saveAndFlush(bike));
        });
    }

    /** Releases the plan bike held for an offer that was declined or expired (SCRUM-56, BR-18). */
    @Transactional
    public void releasePlanHold(String bikeId) {
        change(bikeId, Bike::releasePlanHold);
    }

    /**
     * Puts a bike in MAINTENANCE with no open ticket back into service (SCRUM-72, BR-26). A plan bike that becomes free
     * is announced, so that the waiting list offers it first (SCRUM-55, BR-17).
     */
    @Transactional
    public BikeResponse activate(String id) {
        BikeResponse bike = change(id, Bike::activate);
        if (bike.usage() == BikeUsage.PLAN && bike.state() == BikeState.AVAILABLE) {
            events.publishEvent(new PlanBikeFreed(bike.id(), bike.type()));
        }
        return bike;
    }

    /** Takes an AVAILABLE bike out of service (SCRUM-72). */
    @Transactional
    public BikeResponse deactivate(String id) {
        return change(id, Bike::deactivate);
    }

    /** Retires an AVAILABLE bike or one in MAINTENANCE for good; its dock is freed (SCRUM-72, BR-26). */
    @Transactional
    public BikeResponse retire(String id) {
        return change(id, Bike::retire);
    }

    /** Applies a lifecycle change; a concurrent change of the same bike is refused to be retried. */
    private BikeResponse change(String id, Consumer<Bike> transition) {
        Bike bike = bikeRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("bike not found"));
        transition.accept(bike);
        try {
            return BikeResponse.of(bikeRepository.saveAndFlush(bike));
        } catch (OptimisticLockingFailureException e) {
            throw new BusinessRuleViolationException(CHANGED);
        }
    }

    /**
     * BR-14: an unpaid plan expired, so its bike is free again. Like an activated bike, a free plan bike is announced
     * so that the waiting list offers it to the next applicant first (BR-17, SCRUM-55).
     */
    @Transactional
    public void releaseFromPlan(String bikeId) {
        BikeResponse bike = change(bikeId, Bike::releaseFromPlan);
        if (bike.usage() == BikeUsage.PLAN && bike.state() == BikeState.AVAILABLE) {
            events.publishEvent(new PlanBikeFreed(bike.id(), bike.type()));
        }
    }

    /**
     * The holder ended the plan with its bike docked (SCRUM-53): the bike waits in MAINTENANCE for the operator, whose
     * activation after the inspection offers it to the waiting list first (BR-17).
     */
    @Transactional
    public void returnFromPlan(String bikeId) {
        change(bikeId, Bike::returnFromPlan);
    }

    /** The bike, locked until the caller's transaction ends: it is not ridden, reserved or retired meanwhile. */
    @Transactional
    public BikeResponse lock(String id) {
        return bikeRepository.findByIdForUpdate(id)
            .map(BikeResponse::of)
            .orElseThrow(() -> new ResourceNotFoundException("bike not found"));
    }

    /** The operator inspected the bike returned from a plan (SCRUM-60), so it can be activated again. */
    @Transactional
    public void inspected(String bikeId) {
        change(bikeId, Bike::inspected);
    }

    @Transactional(readOnly = true)
    public BikeResponse get(String id) {
        return bikeRepository.findById(id)
            .map(BikeResponse::of)
            .orElseThrow(() -> new ResourceNotFoundException("bike not found"));
    }
}
