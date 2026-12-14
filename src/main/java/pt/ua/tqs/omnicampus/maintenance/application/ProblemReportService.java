package pt.ua.tqs.omnicampus.maintenance.application;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.dto.BikeResponse;
import pt.ua.tqs.omnicampus.maintenance.api.ProblemReportRequest;
import pt.ua.tqs.omnicampus.maintenance.api.ProblemReportResponse;
import pt.ua.tqs.omnicampus.maintenance.domain.MaintenanceTicket;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketStatus;
import pt.ua.tqs.omnicampus.maintenance.infrastructure.TicketRepository;
import pt.ua.tqs.omnicampus.service.BikeService;
import pt.ua.tqs.omnicampus.service.UserService;

/** Problems end users report with a bike (SCRUM-75, BR-29): each opens a ticket the user can follow. */
@Service
public class ProblemReportService {

    public static final String HELD_BY_ANOTHER = "bike is in use or reserved by another user";
    public static final String ALREADY_REPORTED = "this problem is already reported";
    public static final String TOO_MANY = "you have too many open safety reports";

    private static final Logger LOG = LoggerFactory.getLogger(ProblemReportService.class);

    private final TicketRepository ticketRepository;
    private final BikeService bikes;
    private final BikeHolders holders;
    private final UserService users;
    private final SlaRules sla;
    private final ReportRules reports;
    private final Clock clock;

    public ProblemReportService(TicketRepository ticketRepository, BikeService bikes, BikeHolders holders,
                                UserService users, SlaRules sla, ReportRules reports, Clock clock) {
        this.ticketRepository = ticketRepository;
        this.bikes = bikes;
        this.holders = holders;
        this.users = users;
        this.sla = sla;
        this.reports = reports;
        this.clock = clock;
    }

    /**
     * Opens a ticket for the problem. A safety problem is HIGH and the fleet takes the bike out of service: at once if
     * it is available, or as soon as its ride ends (BR-26). Any other problem is NORMAL and the bike stays in service
     * while the operator triages it. A retired bike takes no report: it never returns to service.
     *
     * <p>A report takes bikes away from others, so it is limited: only its holder reports a bike in use or reserved,
     * the same problem of a bike is reported once while its ticket is open, and a user has a limited number of open
     * safety reports. The rows of the user and then of the bike are locked, so none of these checks can be raced.
     */
    @Transactional
    public ProblemReportResponse report(String reporterEmail, ProblemReportRequest request) {
        String reporterId = users.lockedIdOf(reporterEmail);
        BikeResponse bike = bikes.lock(request.bikeId());
        requireReportable(bike, reporterId);
        TicketSeverity severity = reports.severityOf(request.category());
        requireNewReport(request, severity, reporterId);
        boolean safety = severity == TicketSeverity.HIGH;
        if (safety) {
            bikes.ticketOpened(request.bikeId());
        }
        String description = request.description() == null || request.description().isBlank()
            ? null
            : request.description().trim();
        MaintenanceTicket ticket = ticketRepository.save(MaintenanceTicket.reported(UUID.randomUUID().toString(),
            request.bikeId(), reporterId, request.category(), description, severity, clock.instant(),
            sla.of(severity), safety));
        LOG.info("user {} reported {} on bike {}: {} ticket {}", reporterId, request.category(), request.bikeId(),
            severity, ticket.getId());
        return ProblemReportResponse.of(ticket, bike.frameNumber());
    }

    private void requireReportable(BikeResponse bike, String reporterId) {
        if (bike.state() == BikeState.RETIRED) {
            throw new BusinessRuleViolationException(Bike.RETIRED);
        }
        boolean held = bike.state() == BikeState.IN_USE || bike.state() == BikeState.RESERVED;
        if (held && !holders.isHeldBy(bike.id(), reporterId)) {
            throw new BusinessRuleViolationException(HELD_BY_ANOTHER);
        }
    }

    private void requireNewReport(ProblemReportRequest request, TicketSeverity severity, String reporterId) {
        if (ticketRepository.existsByBikeIdAndCategoryAndStatusNot(request.bikeId(), request.category(),
            TicketStatus.CLOSED)) {
            throw new BusinessRuleViolationException(ALREADY_REPORTED);
        }
        if (severity == TicketSeverity.HIGH && ticketRepository.countByReporterIdAndSeverityAndStatusNot(reporterId,
            severity, TicketStatus.CLOSED) >= reports.maxOpenSafety()) {
            throw new BusinessRuleViolationException(TOO_MANY);
        }
    }

    /** The caller's reports, the latest first, with the status of their tickets. */
    @Transactional(readOnly = true)
    public List<ProblemReportResponse> mine(String reporterEmail) {
        List<MaintenanceTicket> tickets =
            ticketRepository.findByReporterIdOrderByOpenedAtDescIdAsc(users.idOf(reporterEmail));
        Map<String, String> frames = bikes.frameNumbers(tickets.stream().map(MaintenanceTicket::getBikeId).distinct().toList());
        return tickets.stream().map(ticket -> ProblemReportResponse.of(ticket, frames.get(ticket.getBikeId()))).toList();
    }
}
