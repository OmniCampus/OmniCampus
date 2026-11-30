package pt.ua.tqs.omnicampus.service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.AvailabilityCriteria;
import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.domain.TerminalNameInUseException;
import pt.ua.tqs.omnicampus.domain.TerminalNotEmptyException;
import pt.ua.tqs.omnicampus.domain.TerminalNotFoundException;
import pt.ua.tqs.omnicampus.dto.TerminalRequest;
import pt.ua.tqs.omnicampus.dto.TerminalResponse;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.TerminalBikeCount;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;

@Service
public class TerminalService {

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
     * all. End users only see terminals they can use; staff also see deactivated ones.
     */
    @Transactional(readOnly = true)
    public List<TerminalResponse> list(Authentication authentication, BikeType type) {
        boolean staff = authentication.getAuthorities().stream()
            .anyMatch(a -> "ROLE_OPERATOR".equals(a.getAuthority()) || "ROLE_ADMIN".equals(a.getAuthority()));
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
