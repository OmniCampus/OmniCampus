package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.dto.BikeResponse;
import pt.ua.tqs.omnicampus.maintenance.api.ProblemReportRequest;
import pt.ua.tqs.omnicampus.maintenance.api.ProblemReportResponse;
import pt.ua.tqs.omnicampus.maintenance.application.ProblemReportService;
import pt.ua.tqs.omnicampus.maintenance.application.ReportRules;
import pt.ua.tqs.omnicampus.maintenance.application.SlaRules;
import pt.ua.tqs.omnicampus.maintenance.domain.MaintenanceTicket;
import pt.ua.tqs.omnicampus.maintenance.domain.ProblemCategory;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketStatus;
import pt.ua.tqs.omnicampus.maintenance.infrastructure.TicketRepository;
import pt.ua.tqs.omnicampus.service.BikeService;
import pt.ua.tqs.omnicampus.service.UserService;

/** SCRUM-75, BR-29: what a problem report opens, and what it does to the bike. */
class ProblemReportServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    private static final String RIDER = "rider@uvs.example";

    private final TicketRepository tickets = mock(TicketRepository.class);
    private final BikeService bikes = mock(BikeService.class);
    private final UserService users = mock(UserService.class);
    private final ProblemReportService service = new ProblemReportService(tickets, bikes, users,
        new SlaRules(Duration.ofHours(8), Duration.ofHours(48)), new ReportRules(List.of("BRAKES", "LOCK")),
        Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void setUp() {
        when(users.idOf(RIDER)).thenReturn("u-1");
        when(tickets.save(any(MaintenanceTicket.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static BikeResponse bike(BikeState state) {
        return new BikeResponse("b-1", "F-1", BikeType.E_BIKE, BikeUsage.SHORT, state, "t-1", 80, false, null, null,
            true, NOW);
    }

    @ParameterizedTest(name = "{0} -> {1}, takes the bike out of service: {2}")
    @DisplayName("Brakes and lock open a HIGH ticket that takes the bike out of service; any other problem a NORMAL one")
    @CsvSource({
        "BRAKES, HIGH, true, 8",
        "LOCK, HIGH, true, 8",
        "TYRE, NORMAL, false, 48",
        "BATTERY, NORMAL, false, 48",
        "LIGHTS, NORMAL, false, 48",
        "OTHER, NORMAL, false, 48"
    })
    void testSeverityOfCategory(ProblemCategory category, TicketSeverity severity, boolean outOfService, int hours) {
        when(bikes.get("b-1")).thenReturn(bike(BikeState.AVAILABLE));

        ProblemReportResponse report = service.report(RIDER, new ProblemReportRequest("b-1", category, "seen at 10:00"));

        ArgumentCaptor<MaintenanceTicket> saved = ArgumentCaptor.forClass(MaintenanceTicket.class);
        verify(tickets).save(saved.capture());
        MaintenanceTicket ticket = saved.getValue();
        assertThat(ticket.getSeverity()).isEqualTo(severity);
        assertThat(ticket.getDeadline()).isEqualTo(NOW.plus(Duration.ofHours(hours)));
        assertThat(ticket.getReporterId()).isEqualTo("u-1");
        assertThat(ticket.getCategory()).isEqualTo(category);
        assertThat(ticket.holdsBike()).isEqualTo(outOfService);
        assertThat(report.severity()).isEqualTo(severity);
        assertThat(report.status()).isEqualTo(TicketStatus.OPEN);
        assertThat(report.description()).isEqualTo("seen at 10:00");
        if (outOfService) {
            verify(bikes).ticketOpened("b-1");
        } else {
            verify(bikes, never()).ticketOpened(any());
        }
    }

    @Test
    @DisplayName("A retired bike takes no report: it never returns to service (BR-26)")
    void testRetiredBike() {
        when(bikes.get("b-1")).thenReturn(bike(BikeState.RETIRED));

        assertThatThrownBy(() -> service.report(RIDER, new ProblemReportRequest("b-1", ProblemCategory.TYRE, null)))
            .isInstanceOf(BusinessRuleViolationException.class).hasMessage("bike is retired");
        verify(tickets, never()).save(any(MaintenanceTicket.class));
    }

    @Test
    @DisplayName("A blank description is not kept")
    void testBlankDescription() {
        when(bikes.get("b-1")).thenReturn(bike(BikeState.AVAILABLE));

        assertThat(service.report(RIDER, new ProblemReportRequest("b-1", ProblemCategory.OTHER, "  ")).description())
            .isNull();
    }

    @Test
    @DisplayName("My reports are the tickets I reported, the latest first, with their status")
    void testMine() {
        MaintenanceTicket ticket = MaintenanceTicket.reported("k-1", "b-1", "u-1", ProblemCategory.LIGHTS, null,
            TicketSeverity.NORMAL, NOW, Duration.ofHours(48), false);
        when(tickets.findByReporterIdOrderByOpenedAtDescIdAsc("u-1")).thenReturn(List.of(ticket));

        assertThat(service.mine(RIDER)).extracting(ProblemReportResponse::ticketId, ProblemReportResponse::category,
            ProblemReportResponse::status).containsExactly(tuple("k-1", ProblemCategory.LIGHTS, TicketStatus.OPEN));
    }
}
