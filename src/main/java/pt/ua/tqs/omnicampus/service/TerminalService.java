package pt.ua.tqs.omnicampus.service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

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
        Terminal terminal = new Terminal(UUID.randomUUID().toString(), request.name().trim(), request.docks(),
            request.latitude(), request.longitude());
        return TerminalResponse.of(terminalRepository.save(terminal));
    }

    public List<TerminalResponse> list() {
        return terminalRepository.findAll().stream().map(TerminalResponse::of).toList();
    }
}
