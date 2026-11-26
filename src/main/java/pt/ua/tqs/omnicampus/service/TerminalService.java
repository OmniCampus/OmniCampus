package pt.ua.tqs.omnicampus.service;

import java.util.List;
import java.util.UUID;

import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.dto.TerminalRequest;
import pt.ua.tqs.omnicampus.dto.TerminalResponse;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;

@Service
public class TerminalService {

    private final TerminalRepository terminalRepository;

    public TerminalService(TerminalRepository terminalRepository) {
        this.terminalRepository = terminalRepository;
    }

    public TerminalResponse register(TerminalRequest request) {
        String name = request.name().trim();
        if (terminalRepository.existsByNameIgnoreCase(name)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "terminal name already in use");
        }

        Terminal terminal = new Terminal(UUID.randomUUID().toString(), name, request.docks(),
            request.latitude(), request.longitude());
        try {
            return TerminalResponse.of(terminalRepository.saveAndFlush(terminal));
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
    public List<TerminalResponse> list(boolean includeInactive) {
        List<Terminal> terminals = includeInactive ? terminalRepository.findAll() : terminalRepository.findByActiveTrue();
        return terminals.stream().map(TerminalResponse::of).toList();
    }

    @Transactional
    public TerminalResponse deactivate(String id) {
        boolean deactivated = terminalRepository.deactivateIfEmpty(id) == 1;
        Terminal terminal = terminalRepository.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "terminal not found"));
        if (!deactivated) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "terminal still holds bikes");
        }
        return TerminalResponse.of(terminal);
    }
}
