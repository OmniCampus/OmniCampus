package pt.ua.tqs.omnicampus.maintenance.application;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.maintenance.api.AssignTicketRequest;
import pt.ua.tqs.omnicampus.maintenance.api.CloseTicketRequest;
import pt.ua.tqs.omnicampus.maintenance.api.OpenTicketRequest;
import pt.ua.tqs.omnicampus.maintenance.api.TicketResponse;
import pt.ua.tqs.omnicampus.maintenance.domain.MaintenanceTicket;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketStatus;
import pt.ua.tqs.omnicampus.maintenance.infrastructure.TicketRepository;
import pt.ua.tqs.omnicampus.service.BikeService;
import pt.ua.tqs.omnicampus.service.UserService;

/** Maintenance tickets (maintenance module): SLA deadlines (BR-29) and the bike leaving service (BR-26). */
@Service
public class TicketService {

    public static final String NOT_A_TECHNICIAN = "assignee must be a technician";

    private static final Logger LOG = LoggerFactory.getLogger(TicketService.class);

    private final TicketRepository ticketRepository;
    private final BikeService bikes;
    private final UserService users;
    private final SlaRules sla;
    private final Clock clock;

    public TicketService(TicketRepository ticketRepository, BikeService bikes, UserService users, SlaRules sla,
                         Clock clock) {
        this.ticketRepository = ticketRepository;
        this.bikes = bikes;
        this.users = users;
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

    /** Assigns a ticket to a technician; any other user is refused (SCRUM-77, BR-31). */
    @Transactional
    public TicketResponse assign(String ticketId, AssignTicketRequest request) {
        MaintenanceTicket ticket = find(ticketId);
        if (!users.isTechnician(request.technicianId())) {
            throw new BusinessRuleViolationException(NOT_A_TECHNICIAN);
        }
        ticket.assignTo(request.technicianId());
        LOG.info("ticket {} assigned to technician {}", ticket.getId(), request.technicianId());
        return TicketResponse.of(ticketRepository.save(ticket));
    }

    /**
     * The caller, the ticket's technician, closes it with what was done (SCRUM-78, BR-31); the fleet puts the bike back
     * into service if no other ticket of it is open.
     */
    @Transactional
    public TicketResponse close(String ticketId, String technicianEmail, CloseTicketRequest request) {
        MaintenanceTicket ticket = find(ticketId);
        ticket.close(users.idOf(technicianEmail), request.resolution().trim(), clock.instant());
        bikes.ticketClosed(ticket.getBikeId());
        LOG.info("ticket {} closed after {} minutes", ticket.getId(), ticket.timeToRepair().toMinutes());
        return TicketResponse.of(ticketRepository.save(ticket));
    }

    @Transactional(readOnly = true)
    public TicketResponse get(String ticketId) {
        return TicketResponse.of(find(ticketId));
    }

    /** The caller's work list: the tickets assigned to them, the nearest deadline first. */
    @Transactional(readOnly = true)
    public List<TicketResponse> workList(String technicianEmail) {
        return ticketRepository.findByAssignedTechnicianIdAndStatusOrderByDeadlineAscIdAsc(users.idOf(technicianEmail),
            TicketStatus.ASSIGNED).stream().map(TicketResponse::of).toList();
    }

    private MaintenanceTicket find(String ticketId) {
        return ticketRepository.findById(ticketId).orElseThrow(() -> new ResourceNotFoundException("ticket not found"));
    }
}
