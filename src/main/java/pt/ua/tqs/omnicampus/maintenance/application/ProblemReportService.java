package pt.ua.tqs.omnicampus.maintenance.application;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.maintenance.api.ProblemReportRequest;
import pt.ua.tqs.omnicampus.maintenance.api.ProblemReportResponse;
import pt.ua.tqs.omnicampus.maintenance.domain.MaintenanceTicket;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;
import pt.ua.tqs.omnicampus.maintenance.infrastructure.TicketRepository;
import pt.ua.tqs.omnicampus.service.BikeService;
import pt.ua.tqs.omnicampus.service.UserService;

/** Problems end users report with a bike (SCRUM-75, BR-29): each opens a ticket the user can follow. */
@Service
public class ProblemReportService {

    private static final Logger LOG = LoggerFactory.getLogger(ProblemReportService.class);

    private final TicketRepository ticketRepository;
    private final BikeService bikes;
    private final UserService users;
    private final SlaRules sla;
    private final ReportRules reports;
    private final Clock clock;

    public ProblemReportService(TicketRepository ticketRepository, BikeService bikes, UserService users, SlaRules sla,
                                ReportRules reports, Clock clock) {
        this.ticketRepository = ticketRepository;
        this.bikes = bikes;
        this.users = users;
        this.sla = sla;
        this.reports = reports;
        this.clock = clock;
    }

    /**
     * Opens a ticket for the problem. A safety problem is HIGH and the fleet takes the bike out of service: at once if
     * it is available, or as soon as its ride ends (BR-26). Any other problem is NORMAL and the bike stays in service
     * while the operator triages it. A retired bike takes no report: it never returns to service.
     */
    @Transactional
    public ProblemReportResponse report(String reporterEmail, ProblemReportRequest request) {
        if (bikes.get(request.bikeId()).state() == BikeState.RETIRED) {
            throw new BusinessRuleViolationException(Bike.RETIRED);
        }
        TicketSeverity severity = reports.severityOf(request.category());
        boolean safety = severity == TicketSeverity.HIGH;
        if (safety) {
            bikes.ticketOpened(request.bikeId());
        }
        String description = request.description() == null || request.description().isBlank()
            ? null
            : request.description().trim();
        String reporterId = users.idOf(reporterEmail);
        MaintenanceTicket ticket = ticketRepository.save(MaintenanceTicket.reported(UUID.randomUUID().toString(),
            request.bikeId(), reporterId, request.category(), description, severity, clock.instant(),
            sla.of(severity), safety));
        LOG.info("user {} reported {} on bike {}: {} ticket {}", reporterId, request.category(), request.bikeId(),
            severity, ticket.getId());
        return ProblemReportResponse.of(ticket);
    }

    /** The caller's reports, the latest first, with the status of their tickets. */
    @Transactional(readOnly = true)
    public List<ProblemReportResponse> mine(String reporterEmail) {
        return ticketRepository.findByReporterIdOrderByOpenedAtDescIdAsc(users.idOf(reporterEmail)).stream()
            .map(ProblemReportResponse::of).toList();
    }
}
