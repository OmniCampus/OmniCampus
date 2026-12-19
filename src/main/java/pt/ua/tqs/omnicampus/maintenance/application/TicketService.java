package pt.ua.tqs.omnicampus.maintenance.application;

import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.VehicleFaultReported;
import pt.ua.tqs.omnicampus.maintenance.api.AssignTicketRequest;
import pt.ua.tqs.omnicampus.maintenance.api.CloseTicketRequest;
import pt.ua.tqs.omnicampus.maintenance.api.OpenTicketRequest;
import pt.ua.tqs.omnicampus.maintenance.api.TechnicianResponse;
import pt.ua.tqs.omnicampus.maintenance.api.TicketResponse;
import pt.ua.tqs.omnicampus.maintenance.domain.MaintenanceTicket;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;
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
    private final FaultRules faults;
    private final Clock clock;

    public TicketService(TicketRepository ticketRepository, BikeService bikes, UserService users, SlaRules sla,
                         FaultRules faults, Clock clock) {
        this.ticketRepository = ticketRepository;
        this.bikes = bikes;
        this.users = users;
        this.sla = sla;
        this.faults = faults;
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
        return response(ticket);
    }

    /**
     * Opens a ticket for a fault the fleet reported (SCRUM-82, BR-29): brakes and lock are HIGH, every other code
     * NORMAL, and a code with a ticket still open opens no second one. The fleet takes the bike out of service as for
     * any other ticket (BR-26). It runs in the transaction of the fault event, so it takes none of its own.
     */
    public void openForFault(String bikeId, String code) {
        if (ticketRepository.existsByBikeIdAndFaultCodeAndStatusNot(bikeId, code, TicketStatus.CLOSED)) {
            LOG.info("fault {} of bike {} still has an open ticket", code, bikeId);
            return;
        }
        TicketSeverity severity = faults.severityOf(code);
        bikes.ticketOpened(bikeId);
        MaintenanceTicket ticket = ticketRepository.save(MaintenanceTicket.forFault(UUID.randomUUID().toString(),
            bikeId, severity, code, clock.instant(), sla.of(severity)));
        LOG.info("{} ticket {} opened for the fault {} of bike {}", severity, ticket.getId(), code, bikeId);
    }

    /**
     * A fault of a known bike (SCRUM-82), in the transaction that received it, so a fault is never recorded without
     * its ticket. A retired bike gets none: it never returns to service (BR-26). The ticket opens at the platform
     * clock, not at the event's timestamp: that one comes from the bike's clock and only orders telemetry readings.
     */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onVehicleFaultReported(VehicleFaultReported event) {
        if (bikes.isRetired(event.bikeId())) {
            LOG.info("fault {} of retired bike {} opened no ticket", event.code(), event.bikeId());
            return;
        }
        openForFault(event.bikeId(), event.code());
    }

    /** Assigns a ticket to a technician; any other user is refused (SCRUM-77, BR-31). */
    @Transactional
    public TicketResponse assign(String ticketId, AssignTicketRequest request) {
        MaintenanceTicket ticket = findForUpdate(ticketId);
        if (!users.isTechnician(request.technicianId())) {
            throw new BusinessRuleViolationException(NOT_A_TECHNICIAN);
        }
        ticket.assignTo(request.technicianId());
        LOG.info("ticket {} assigned to technician {}", ticket.getId(), request.technicianId());
        return response(ticketRepository.save(ticket));
    }

    /**
     * The caller, the ticket's technician, closes it with what was done (SCRUM-78, BR-31); the fleet puts the bike back
     * into service if no other ticket of it is open.
     */
    @Transactional
    public TicketResponse close(String ticketId, String technicianEmail, CloseTicketRequest request) {
        MaintenanceTicket ticket = findForUpdate(ticketId);
        ticket.close(users.idOf(technicianEmail), request.resolution().trim(), clock.instant());
        // A report that left the bike in service did not take it out, so closing it does not put it back (SCRUM-75).
        if (ticket.holdsBike()) {
            bikes.ticketClosed(ticket.getBikeId());
        }
        LOG.info("ticket {} closed after {} minutes", ticket.getId(), ticket.timeToRepair().toMinutes());
        return response(ticketRepository.save(ticket));
    }

    @Transactional(readOnly = true)
    public TicketResponse get(String ticketId) {
        return response(find(ticketId));
    }

    /** The tickets of a bike, the latest first (SCRUM-82): the operator sees what a fault opened for it. */
    @Transactional(readOnly = true)
    public List<TicketResponse> ofBike(String bikeId) {
        return responses(ticketRepository.findByBikeIdOrderByOpenedAtDescIdAsc(bikeId));
    }

    /** The technicians a ticket can be assigned to, by name. */
    @Transactional(readOnly = true)
    public List<TechnicianResponse> technicians() {
        return users.technicians().stream().map(TechnicianResponse::of).toList();
    }

    /** The caller's work list: the tickets assigned to them, the nearest deadline first. */
    @Transactional(readOnly = true)
    public List<TicketResponse> workList(String technicianEmail) {
        return responses(ticketRepository.findByAssignedTechnicianIdAndStatusOrderByDeadlineAscIdAsc(
            users.idOf(technicianEmail), TicketStatus.ASSIGNED));
    }

    /**
     * The operator's queue (SCRUM-79, BR-30): the tickets not closed, BREACHED first, then AT_RISK, then ON_TRACK, and
     * by deadline within each flag.
     */
    @Transactional(readOnly = true)
    public List<TicketResponse> queue() {
        return responses(ticketRepository.findByStatusNot(TicketStatus.CLOSED)).stream()
            .sorted(Comparator.comparing(TicketResponse::sla).thenComparing(TicketResponse::deadline)
                .thenComparing(TicketResponse::id))
            .toList();
    }

    private TicketResponse response(MaintenanceTicket ticket) {
        return responses(List.of(ticket)).getFirst();
    }

    /** The tickets with the frame numbers of their bikes, read in one query. */
    private List<TicketResponse> responses(List<MaintenanceTicket> tickets) {
        Map<String, String> frames = bikes.frameNumbers(tickets.stream().map(MaintenanceTicket::getBikeId).distinct().toList());
        return tickets.stream().map(ticket -> TicketResponse.of(ticket, frames.get(ticket.getBikeId()),
            ticket.slaFlag(clock.instant(), sla.atRiskPercent()))).toList();
    }

    private MaintenanceTicket find(String ticketId) {
        return ticketRepository.findById(ticketId).orElseThrow(() -> new ResourceNotFoundException("ticket not found"));
    }

    /** Locks the ticket row, so an assign and a close of the same ticket are serialised. */
    private MaintenanceTicket findForUpdate(String ticketId) {
        return ticketRepository.findByIdForUpdate(ticketId)
            .orElseThrow(() -> new ResourceNotFoundException("ticket not found"));
    }
}
