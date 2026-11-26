package pt.ua.tqs.omnicampus.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.dto.TerminalRequest;
import pt.ua.tqs.omnicampus.dto.TerminalResponse;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;

@Service
public class TerminalService {

    private final TerminalRepository terminalRepository;
    private final BikeRepository bikeRepository;
    private final Clock clock;
    private final Duration telemetryMaxAge;

    public TerminalService(TerminalRepository terminalRepository, BikeRepository bikeRepository, Clock clock,
                           @Value("${app.availability.telemetry-max-age:5m}") Duration telemetryMaxAge) {
        this.terminalRepository = terminalRepository;
        this.bikeRepository = bikeRepository;
        this.clock = clock;
        this.telemetryMaxAge = telemetryMaxAge;
    }

    public TerminalResponse register(TerminalRequest request) {
        String name = request.name().trim();
        if (terminalRepository.existsByNameIgnoreCase(name)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "terminal name already in use");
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
            throw new ResponseStatusException(HttpStatus.CONFLICT, "terminal name already in use");
        }
    }

    /** Lists the terminals with their free docks and the bikes available for short use (BR-04), of one type or all. */
    @Transactional(readOnly = true)
    public List<TerminalResponse> list(BikeType type) {
        // Telemetry older than the maximum age no longer says where the bike is or that it works (BR-04).
        Instant telemetrySince = clock.instant().minus(telemetryMaxAge);
        Map<String, List<Bike>> docked = bikeRepository.findByTerminalIsNotNull().stream()
            .collect(Collectors.groupingBy(bike -> bike.getTerminal().getId()));
        return terminalRepository.findAll().stream()
            .map(t -> {
                List<Bike> bikes = docked.getOrDefault(t.getId(), List.of());
                Map<BikeType, Long> available = bikes.stream()
                    .filter(bike -> bike.isAvailableForShortUse(telemetrySince))
                    .collect(Collectors.groupingBy(Bike::getType, Collectors.counting()));
                return TerminalResponse.of(t, bikes.size(), available, type);
            })
            .toList();
    }

    /** A terminal holding bikes cannot be deactivated (BR-27). */
    @Transactional
    public TerminalResponse deactivate(String id) {
        // Same lock as bike registration, so a bike cannot be docked while the terminal is being deactivated.
        Terminal terminal = terminalRepository.findByIdForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "terminal not found"));
        if (bikeRepository.countByTerminalId(id) > 0) {
            throw new BusinessRuleViolationException("terminal still holds bikes");
        }
        terminal.setActive(false);
        return TerminalResponse.empty(terminalRepository.save(terminal));
    }
}
