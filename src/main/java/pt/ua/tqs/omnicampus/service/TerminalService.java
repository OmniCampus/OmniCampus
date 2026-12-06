package pt.ua.tqs.omnicampus.service;

import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import pt.ua.tqs.omnicampus.domain.AvailabilityCriteria;
import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.GeoDistance;
import pt.ua.tqs.omnicampus.domain.NearbyTerminal;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.domain.TerminalFullException;
import pt.ua.tqs.omnicampus.domain.TerminalNameInUseException;
import pt.ua.tqs.omnicampus.domain.TerminalNotEmptyException;
import pt.ua.tqs.omnicampus.domain.TerminalNeed;
import pt.ua.tqs.omnicampus.domain.TerminalNotFoundException;
import pt.ua.tqs.omnicampus.dto.NearestTerminalResponse;
import pt.ua.tqs.omnicampus.dto.TerminalRequest;
import pt.ua.tqs.omnicampus.dto.TerminalResponse;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.TerminalBikeCount;
import pt.ua.tqs.omnicampus.repository.TerminalOccupancy;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;

@Service
public class TerminalService {

    public static final String TERMINAL_NOT_ACTIVE = "terminal is not active";
    /** How many nearby terminals are offered when a terminal is full. */
    static final int NEAREST = 3;
    public static final String NO_STARTING_POINT = "location or starting terminal required";
    public static final String INVALID_LOCATION = "invalid location";
    private static final double MAX_LATITUDE = 90;
    private static final double MAX_LONGITUDE = 180;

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
    public List<NearestTerminalResponse> nearest(Double latitude, Double longitude, String from, BikeType type,
                                                 TerminalNeed need) {
        double fromLatitude;
        double fromLongitude;
        if (latitude != null && longitude != null) {
            if (Math.abs(latitude) > MAX_LATITUDE || Math.abs(longitude) > MAX_LONGITUDE) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, INVALID_LOCATION);
            }
            fromLatitude = latitude;
            fromLongitude = longitude;
        } else if (from != null && latitude == null && longitude == null) {
            Terminal start = terminalRepository.findById(from).orElseThrow(TerminalNotFoundException::new);
            fromLatitude = start.getLatitude();
            fromLongitude = start.getLongitude();
        } else {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, NO_STARTING_POINT);
        }
        // As an end user sees them: active terminals only, with the bikes on offer (BR-04).
        return NearestTerminals.rank(list(Role.END_USER, type), fromLatitude, fromLongitude, need);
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

    /** The active terminals with a free dock nearest to {@code from}, the nearest first. */
    @Transactional(readOnly = true)
    public List<NearbyTerminal> nearestWithFreeDocks(Terminal from) {
        Map<String, Long> docked = bikeRepository.countDockedByTerminal().stream()
            .collect(Collectors.toMap(TerminalOccupancy::terminalId, TerminalOccupancy::docked));
        return terminalRepository.findByActiveTrue().stream()
            .filter(t -> !t.getId().equals(from.getId()))
            .map(t -> new NearbyTerminal(t.getId(), t.getName(), (int) (t.getDocks() - docked.getOrDefault(t.getId(), 0L)),
                Math.round(GeoDistance.meters(from.getLatitude(), from.getLongitude(), t.getLatitude(), t.getLongitude()))))
            .filter(t -> t.freeDocks() > 0)
            .sorted(Comparator.comparingLong(NearbyTerminal::distanceMeters).thenComparing(NearbyTerminal::name))
            .limit(NEAREST)
            .toList();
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
}
