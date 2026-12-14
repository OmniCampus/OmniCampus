package pt.ua.tqs.omnicampus.fleet.application;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.PlanBikeFreed;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.fleet.api.BikeInTransitResponse;
import pt.ua.tqs.omnicampus.fleet.api.RelocateBikeRequest;
import pt.ua.tqs.omnicampus.fleet.api.RelocationResponse;
import pt.ua.tqs.omnicampus.fleet.domain.BikeRelocation;
import pt.ua.tqs.omnicampus.fleet.infrastructure.BikeRelocationRepository;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.service.BikeService;
import pt.ua.tqs.omnicampus.service.TerminalService;
import pt.ua.tqs.omnicampus.service.UserService;

/** The operator moves bikes between terminals (SCRUM-74, BR-28, BR-05); each move goes into the bike's history. */
@Service
public class RelocationService {

    private final BikeRepository bikes;
    private final BikeRelocationRepository relocations;
    private final TerminalService terminals;
    private final UserService users;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public RelocationService(BikeRepository bikes, BikeRelocationRepository relocations, TerminalService terminals,
                             UserService users, ApplicationEventPublisher events, Clock clock) {
        this.bikes = bikes;
        this.relocations = relocations;
        this.terminals = terminals;
        this.users = users;
        this.events = events;
        this.clock = clock;
    }

    /**
     * Starts moving the bike to the terminal: it must be AVAILABLE or in MAINTENANCE (BR-28) and the terminal active
     * with a free dock (BR-05), which is kept for the bike until it arrives. The terminal stays locked until the end
     * of the transaction, as when a bike is docked, so two bikes never take its last dock.
     */
    @Transactional
    public RelocationResponse start(String email, String bikeId, RelocateBikeRequest request) {
        Bike bike = bike(bikeId);
        bike.checkRelocatable(request.toTerminalId());
        Terminal to = terminals.dockingTerminal(request.toTerminalId(), email);
        String from = bike.getTerminal() == null ? null : bike.getTerminal().getId();
        bike.startRelocation(to);
        save(bike);
        BikeRelocation relocation = BikeRelocation.start(UUID.randomUUID().toString(), bikeId, from, to.getId(),
            users.idOf(email), clock.instant());
        try {
            return RelocationResponse.of(relocations.saveAndFlush(relocation));
        } catch (DataIntegrityViolationException e) {
            // uq_relocations_in_transit: a concurrent request started moving the same bike.
            throw new BusinessRuleViolationException(Bike.ALREADY_IN_TRANSIT);
        }
    }

    /**
     * The operator confirms the bike arrived: it is docked at the target and, if free, offered again (BR-04); a free
     * plan bike goes to the waiting list first (SCRUM-55).
     */
    @Transactional
    public RelocationResponse arrive(String bikeId) {
        Bike bike = bike(bikeId);
        bike.confirmArrival();
        save(bike);
        BikeRelocation relocation = relocations.findByBikeIdAndArrivedAtIsNull(bikeId)
            .orElseThrow(() -> new IllegalStateException("a bike in transit has an open relocation"));
        relocation.arrived(clock.instant());
        if (bike.getUsage() == BikeUsage.PLAN && bike.getState() == BikeState.AVAILABLE) {
            events.publishEvent(new PlanBikeFreed(bike.getId(), bike.getType()));
        }
        return RelocationResponse.of(relocations.save(relocation));
    }

    /** The relocations of the bike, the latest first. */
    @Transactional(readOnly = true)
    public List<RelocationResponse> history(String bikeId) {
        bike(bikeId);
        return relocations.findByBikeIdOrderByStartedAtDescIdDesc(bikeId).stream().map(RelocationResponse::of).toList();
    }

    /** The bikes in transit, the longest on their way first. */
    @Transactional(readOnly = true)
    public List<BikeInTransitResponse> inTransit() {
        List<BikeRelocation> open = relocations.findByArrivedAtIsNullOrderByStartedAtAscIdAsc();
        Map<String, String> frames = bikes.findAllById(open.stream().map(BikeRelocation::getBikeId).toList()).stream()
            .collect(Collectors.toMap(Bike::getId, Bike::getFrameNumber));
        return open.stream().map(relocation -> new BikeInTransitResponse(relocation.getBikeId(),
            frames.get(relocation.getBikeId()), relocation.getToTerminalId(), relocation.getStartedAt())).toList();
    }

    private Bike bike(String id) {
        return bikes.findById(id).orElseThrow(() -> new ResourceNotFoundException("bike not found"));
    }

    private void save(Bike bike) {
        try {
            bikes.saveAndFlush(bike);
        } catch (OptimisticLockingFailureException e) {
            throw new BusinessRuleViolationException(BikeService.CHANGED);
        }
    }
}
