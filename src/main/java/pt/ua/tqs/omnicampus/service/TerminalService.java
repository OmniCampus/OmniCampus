package pt.ua.tqs.omnicampus.service;

import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.AvailabilityCriteria;
import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeOffer;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.InvalidRequestException;
import pt.ua.tqs.omnicampus.domain.NearbyTerminal;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.domain.TerminalFullException;
import pt.ua.tqs.omnicampus.domain.TerminalNameInUseException;
import pt.ua.tqs.omnicampus.domain.TerminalNotEmptyException;
import pt.ua.tqs.omnicampus.domain.TerminalNeed;
import pt.ua.tqs.omnicampus.domain.TerminalNotFoundException;
import pt.ua.tqs.omnicampus.dto.DockedBikeResponse;
import pt.ua.tqs.omnicampus.dto.NearestTerminalQuery;
import pt.ua.tqs.omnicampus.dto.NearestTerminalResponse;
import pt.ua.tqs.omnicampus.dto.TerminalDetailsResponse;
import pt.ua.tqs.omnicampus.dto.TerminalRequest;
import pt.ua.tqs.omnicampus.dto.TerminalResponse;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.TerminalBikeCount;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;

@Service
public class TerminalService {

    public static final String TERMINAL_NOT_ACTIVE = "terminal is not active";
    /** How many nearby terminals are offered when a terminal is full. */
    static final int NEAREST = 3;
    public static final String NO_STARTING_POINT = "give either a location (latitude and longitude) or a starting terminal";

    private final TerminalRepository terminalRepository;
    private final BikeRepository bikeRepository;
    private final Clock clock;
    private final AvailabilityRules availability;

    public TerminalService(TerminalRepository terminalRepository, BikeRepository bikeRepository, Clock clock,
                           AvailabilityRules availability) {
        this.terminalRepository = terminalRepository;
        this.bikeRepository = bikeRepository;
        this.clock = clock;
        this.availability = availability;
    }

    public TerminalResponse register(TerminalRequest request) {
        String name = request.name().trim();
        if (terminalRepository.existsByNameIgnoreCase(name)) {
            throw new TerminalNameInUseException();
        }

        Terminal terminal = new Terminal(UUID.randomUUID().toString(), name, request.docks(),
            request.latitude(), request.longitude());
        try {
            return TerminalResponse.empty(terminalRepository.saveAndFlush(terminal));
        } catch (DataIntegrityViolationException e) {
            String cause = NestedExceptionUtils.getMostSpecificCause(e).getMessage();
            if (cause == null || !cause.contains("uq_terminals_name")) {
                throw e;
            }
            // Lost a race against a concurrent registration of the same name.
            throw new TerminalNameInUseException();
        }
    }

    /**
     * Lists the terminals with their free docks and the bikes available for short use (BR-04), of one type or
     * all. End users only see terminals they can use; staff, technicians and client managers included, also see
     * deactivated ones.
     */
    @Transactional(readOnly = true)
    public List<TerminalResponse> list(Role viewer, BikeType type) {
        boolean staff = viewer.isStaff();
        // Telemetry older than the maximum age no longer says where the bike is or that it works, and a bike below
        // the battery threshold is left to charge (BR-04).
        AvailabilityCriteria criteria = availability.at(clock.instant());
        Map<String, List<TerminalBikeCount>> counts = bikeRepository
            .countDockedByTerminalAndType(Bike.OFFERED_STATE, Bike.OFFERED_USAGE, criteria.telemetrySince(),
                criteria.batteryThreshold()).stream()
            .collect(Collectors.groupingBy(TerminalBikeCount::terminalId));
        List<Terminal> terminals = staff ? terminalRepository.findAll() : terminalRepository.findByActiveTrue();
        return terminals.stream()
            .map(t -> {
                List<TerminalBikeCount> rows = counts.getOrDefault(t.getId(), List.of());
                long docked = rows.stream().mapToLong(TerminalBikeCount::docked).sum();
                Map<BikeType, Long> available = rows.stream()
                    .collect(Collectors.toMap(TerminalBikeCount::type, TerminalBikeCount::available));
                return TerminalResponse.of(t, docked, available, type);
            })
            .toList();
    }

    /**
     * The active terminals nearest to the user (SCRUM-44), from their location or, when they do not share it, from a
     * terminal they choose: the ones with an available bike of the type, with a free dock, or all of them.
     */
    @Transactional(readOnly = true)
    public List<NearestTerminalResponse> nearest(NearestTerminalQuery query) {
        TerminalNeed need = NearestTerminals.needFor(query.type(), query.need());
        double fromLatitude;
        double fromLongitude;
        if (query.latitude() != null && query.longitude() != null && query.from() == null) {
            fromLatitude = query.latitude();
            fromLongitude = query.longitude();
        } else if (query.from() != null && query.latitude() == null && query.longitude() == null) {
            // A deactivated terminal is hidden from end users, so it cannot be chosen either: not found, as in the list.
            Terminal start = terminalRepository.findById(query.from()).filter(Terminal::isActive)
                .orElseThrow(TerminalNotFoundException::new);
            fromLatitude = start.getLatitude();
            fromLongitude = start.getLongitude();
        } else {
            throw new InvalidRequestException(NO_STARTING_POINT);
        }
        // As an end user sees them: active terminals only, with the bikes on offer (BR-04).
        return NearestTerminals.rank(list(Role.END_USER, query.type()), fromLatitude, fromLongitude, need).stream()
            .limit(query.limitOrDefault())
            .toList();
    }

    /**
     * The terminal where a bike is about to be docked, locked until the transaction ends, as in bike registration: it
     * must be active and have a free dock (BR-05). A full terminal is refused with the nearest ones that have a free
     * dock.
     */
    @Transactional
    public Terminal dockingTerminal(String id) {
        Terminal terminal = terminalRepository.findByIdForUpdate(id).orElseThrow(TerminalNotFoundException::new);
        if (!terminal.isActive()) {
            throw new BusinessRuleViolationException(TERMINAL_NOT_ACTIVE);
        }
        if (bikeRepository.countByTerminalId(id) >= terminal.getDocks()) {
            throw new TerminalFullException(nearestWithFreeDocks(terminal));
        }
        return terminal;
    }

    /** The active terminals with a free dock nearest to {@code from}, the nearest first (the SCRUM-44 rule). */
    @Transactional(readOnly = true)
    public List<NearbyTerminal> nearestWithFreeDocks(Terminal from) {
        return NearestTerminals.withFreeDocks(list(Role.END_USER, null), from.getId(), from.getLatitude(),
            from.getLongitude(), NEAREST);
    }

    /**
     * A terminal holding bikes cannot be deactivated (BR-27). The terminal row is locked first, as in bike
     * registration, so a bike docked concurrently is either counted here or refused by the registration.
     */
    @Transactional
    public TerminalResponse deactivate(String id) {
        Terminal terminal = terminalRepository.findByIdForUpdate(id).orElseThrow(TerminalNotFoundException::new);
        if (bikeRepository.countByTerminalId(id) > 0) {
            throw new TerminalNotEmptyException();
        }
        terminal.setActive(false);
        return TerminalResponse.empty(terminalRepository.save(terminal));
    }

    /**
     * The details of a terminal (SCRUM-43): its free docks and its short-use bikes with type, battery and whether each
     * can be reserved or is charging (BR-04), the reservable ones first, then by battery. As in the list, end users
     * only see terminals they can use.
     */
    @Transactional(readOnly = true)
    public TerminalDetailsResponse details(Role viewer, String id) {
        Terminal terminal = terminalRepository.findById(id).orElseThrow(TerminalNotFoundException::new);
        if (!terminal.isActive() && !viewer.isStaff()) {
            throw new TerminalNotFoundException();
        }
        AvailabilityCriteria criteria = availability.at(clock.instant());
        List<DockedBikeResponse> bikes = bikeRepository
            .findByTerminalId(id).stream()
            .map(bike -> DockedBikeResponse.of(bike, BikeOffer.of(bike, criteria)))
            .sorted(Comparator.comparing(DockedBikeResponse::offer)
                .thenComparing(DockedBikeResponse::batteryPct, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(DockedBikeResponse::frameNumber))
            .toList();
        return TerminalDetailsResponse.of(terminal, bikeRepository.countByTerminalId(id), bikes);
    }
}
