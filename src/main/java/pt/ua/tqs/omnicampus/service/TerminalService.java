package pt.ua.tqs.omnicampus.service;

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

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.dto.TerminalRequest;
import pt.ua.tqs.omnicampus.dto.TerminalResponse;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.TerminalBikeCount;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;

@Service
public class TerminalService {

    private final TerminalRepository terminalRepository;
    private final BikeRepository bikeRepository;

    public TerminalService(TerminalRepository terminalRepository, BikeRepository bikeRepository) {
        this.terminalRepository = terminalRepository;
        this.bikeRepository = bikeRepository;
    }

    public TerminalResponse register(TerminalRequest request) {
        String name = request.name().trim();
        if (terminalRepository.existsByNameIgnoreCase(name)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "terminal name already in use");
        }

        Terminal terminal = new Terminal(UUID.randomUUID().toString(), name, request.docks(),
            request.latitude(), request.longitude());
        try {
            return TerminalResponse.of(terminalRepository.saveAndFlush(terminal), 0);
        } catch (DataIntegrityViolationException e) {
            String cause = NestedExceptionUtils.getMostSpecificCause(e).getMessage();
            if (cause == null || !cause.contains("uq_terminals_name")) {
                throw e;
            }
            // Lost a race against a concurrent registration of the same name.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "terminal name already in use");
        }
    }

    /** End users only see terminals they can use; staff also see deactivated ones. */
    @Transactional(readOnly = true)
    public List<TerminalResponse> list(boolean includeInactive) {
        Map<String, Long> docked = bikeRepository.countDockedByTerminal().stream()
            .collect(Collectors.toMap(TerminalBikeCount::terminalId, TerminalBikeCount::bikes));
        List<Terminal> terminals = includeInactive ? terminalRepository.findAll() : terminalRepository.findByActiveTrue();
        return terminals.stream()
            .map(t -> TerminalResponse.of(t, docked.getOrDefault(t.getId(), 0L)))
            .toList();
    }

    /**
     * A terminal holding bikes cannot be deactivated (BR-27). The terminal row is locked first, as in bike
     * registration, so a bike docked concurrently is either counted here or refused by the registration.
     */
    @Transactional
    public TerminalResponse deactivate(String id) {
        Terminal terminal = terminalRepository.findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException("terminal not found"));
        if (bikeRepository.countByTerminalId(id) > 0) {
            throw new BusinessRuleViolationException("terminal still holds bikes");
        }
        terminal.setActive(false);
        return TerminalResponse.of(terminalRepository.save(terminal), 0);
    }
}
