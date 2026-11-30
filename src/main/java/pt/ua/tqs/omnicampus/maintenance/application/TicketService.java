package pt.ua.tqs.omnicampus.maintenance.application;

import java.time.Clock;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.maintenance.api.OpenTicketRequest;
import pt.ua.tqs.omnicampus.maintenance.api.TicketResponse;
import pt.ua.tqs.omnicampus.maintenance.domain.MaintenanceTicket;
import pt.ua.tqs.omnicampus.maintenance.infrastructure.TicketRepository;
import pt.ua.tqs.omnicampus.service.BikeService;

/** Maintenance tickets (maintenance module): SLA deadlines (BR-29) and the bike leaving service (BR-26). */
@Service
public class TicketService {

    private static final Logger LOG = LoggerFactory.getLogger(TicketService.class);

    private final TicketRepository ticketRepository;
    private final BikeService bikes;
    private final SlaRules sla;
    private final Clock clock;

    public TicketService(TicketRepository ticketRepository, BikeService bikes, SlaRules sla, Clock clock) {
        this.ticketRepository = ticketRepository;
        this.bikes = bikes;
        this.sla = sla;
        this.clock = clock;
    }

    /**
     * Opens a ticket for a bike, due by the SLA of its severity. The fleet takes the bike out of service: at once if
     * it is available, or as soon as its ride ends.
     */
    @Transactional
    public TicketResponse open(OpenTicketRequest request) {
        bikes.ticketOpened(request.bikeId());
        MaintenanceTicket ticket = ticketRepository.save(MaintenanceTicket.open(UUID.randomUUID().toString(),
            request.bikeId(), request.severity(), request.description(), clock.instant(), sla.of(request.severity())));
        LOG.info("{} ticket {} opened for bike {}", ticket.getSeverity(), ticket.getId(), ticket.getBikeId());
        return TicketResponse.of(ticket);
    }
}
