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
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.VehicleFaultReported;
import pt.ua.tqs.omnicampus.maintenance.api.AssignTicketRequest;
import pt.ua.tqs.omnicampus.maintenance.api.CloseTicketRequest;
import pt.ua.tqs.omnicampus.maintenance.api.OpenTicketRequest;
import pt.ua.tqs.omnicampus.maintenance.api.TicketResponse;
import pt.ua.tqs.omnicampus.maintenance.application.FaultRules;
import pt.ua.tqs.omnicampus.maintenance.application.SlaRules;
import pt.ua.tqs.omnicampus.maintenance.application.TicketService;
import pt.ua.tqs.omnicampus.maintenance.domain.MaintenanceTicket;
import pt.ua.tqs.omnicampus.maintenance.domain.ProblemCategory;
import pt.ua.tqs.omnicampus.maintenance.domain.SlaFlag;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketStatus;
import pt.ua.tqs.omnicampus.maintenance.infrastructure.TicketRepository;
import pt.ua.tqs.omnicampus.service.BikeService;
import pt.ua.tqs.omnicampus.service.UserService;

class TicketServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-24T10:00:00Z");

    private final TicketRepository tickets = mock(TicketRepository.class);
    private final BikeService bikes = mock(BikeService.class);
    private final UserService users = mock(UserService.class);
    private final TicketService service = new TicketService(tickets, bikes, users,
        new SlaRules(Duration.ofHours(8), Duration.ofHours(48), 25),
        new FaultRules(List.of("BRAKE", "LOCK")), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    @DisplayName("A fault opens a ticket with its code, due by the SLA of its severity, and the bike leaves service")
    void testOpenForFault() {
        when(tickets.save(any(MaintenanceTicket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.openForFault("b-1", "BRAKE");

        ArgumentCaptor<MaintenanceTicket> saved = ArgumentCaptor.forClass(MaintenanceTicket.class);
        verify(tickets).save(saved.capture());
        assertThat(saved.getValue().getFaultCode()).isEqualTo("BRAKE");
        assertThat(saved.getValue().getSeverity()).isEqualTo(TicketSeverity.HIGH);
        assertThat(saved.getValue().getDeadline()).isEqualTo(NOW.plus(Duration.ofHours(8)));
        assertThat(saved.getValue().getStatus()).isEqualTo(TicketStatus.OPEN);
        verify(bikes).ticketOpened("b-1");
    }

    @Test
    @DisplayName("A fault of a retired bike opens no ticket and the bike stays as it is (BR-26)")
    void testFaultOfRetiredBike() {
        when(bikes.isRetired("b-1")).thenReturn(true);

        service.onVehicleFaultReported(new VehicleFaultReported("b-1", "BRAKE"));

        verify(tickets, never()).save(any(MaintenanceTicket.class));
        verify(bikes, never()).ticketOpened(any());
    }

    @Test
    @DisplayName("A fault whose code has a ticket still open opens no second ticket and leaves the bike as it is (BR-29)")
    void testRepeatedFault() {
        when(tickets.existsByBikeIdAndFaultCodeAndStatusNot("b-1", "BRAKE", TicketStatus.CLOSED)).thenReturn(true);

        service.openForFault("b-1", "BRAKE");

        verify(tickets, never()).save(any(MaintenanceTicket.class));
        verify(bikes, never()).ticketOpened(any());
    }

    @Test
    @DisplayName("A fault without an open ticket of its code opens a NORMAL ticket, due 48 hours later (BR-29)")
    void testFaultWithoutOpenTicket() {
        when(tickets.save(any(MaintenanceTicket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.openForFault("b-1", "BATTERY");

        ArgumentCaptor<MaintenanceTicket> saved = ArgumentCaptor.forClass(MaintenanceTicket.class);
        verify(tickets).save(saved.capture());
        assertThat(saved.getValue().getSeverity()).isEqualTo(TicketSeverity.NORMAL);
        assertThat(saved.getValue().getDeadline()).isEqualTo(NOW.plus(Duration.ofHours(48)));
    }

    @Test
    @DisplayName("Opening a ticket takes the bike out of service and sets the deadline of its severity")
    void testOpen() {
        when(tickets.save(any(MaintenanceTicket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TicketResponse ticket = service.open(new OpenTicketRequest("b-1", TicketSeverity.NORMAL, "flat tyre"));

        assertThat(ticket.status()).isEqualTo(TicketStatus.OPEN);
        assertThat(ticket.deadline()).isEqualTo(NOW.plus(Duration.ofHours(48)));
        assertThat(ticket.bikeId()).isEqualTo("b-1");
        verify(bikes).ticketOpened("b-1");
    }

    private MaintenanceTicket stored(String id) {
        MaintenanceTicket ticket = MaintenanceTicket.open(id, "b-1", TicketSeverity.HIGH, null, NOW, Duration.ofHours(8));
        when(tickets.findById(id)).thenReturn(Optional.of(ticket));
        when(tickets.findByIdForUpdate(id)).thenReturn(Optional.of(ticket));
        when(tickets.save(ticket)).thenReturn(ticket);
        return ticket;
    }

    @Test
    @DisplayName("A ticket is assigned only to a technician (BR-31)")
    void testAssign() {
        MaintenanceTicket ticket = stored("k-1");
        when(users.isTechnician("tech-1")).thenReturn(true);
        when(users.isTechnician("rider-1")).thenReturn(false);

        assertThatThrownBy(() -> service.assign("k-1", new AssignTicketRequest("rider-1")))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("assignee must be a technician");
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);

        TicketResponse assigned = service.assign("k-1", new AssignTicketRequest("tech-1"));
        assertThat(assigned.status()).isEqualTo(TicketStatus.ASSIGNED);
        assertThat(assigned.assignedTechnicianId()).isEqualTo("tech-1");
        assertThatThrownBy(() -> service.assign("nope", new AssignTicketRequest("tech-1")))
            .isInstanceOf(ResourceNotFoundException.class).hasMessage("ticket not found");
    }

    @Test
    @DisplayName("Assigning a ticket locks it, so a concurrent close is not overwritten (BR-31)")
    void testAssignLocksTheTicket() {
        MaintenanceTicket ticket = MaintenanceTicket.open("k-1", "b-1", TicketSeverity.NORMAL, null, NOW,
            Duration.ofHours(48));
        when(tickets.findById("k-1")).thenReturn(Optional.of(ticket));
        when(tickets.findByIdForUpdate("k-1")).thenReturn(Optional.of(ticket));
        when(tickets.save(ticket)).thenReturn(ticket);
        when(users.isTechnician("tech-1")).thenReturn(true);

        service.assign("k-1", new AssignTicketRequest("tech-1"));

        verify(tickets).findByIdForUpdate("k-1");
    }

    @Test
    @DisplayName("Closing a ticket locks it, so a concurrent assign is not overwritten (BR-31)")
    void testCloseLocksTheTicket() {
        MaintenanceTicket ticket = MaintenanceTicket.open("k-1", "b-1", TicketSeverity.NORMAL, null, NOW,
            Duration.ofHours(48));
        ticket.assignTo("tech-1");
        when(tickets.findById("k-1")).thenReturn(Optional.of(ticket));
        when(tickets.findByIdForUpdate("k-1")).thenReturn(Optional.of(ticket));
        when(tickets.save(ticket)).thenReturn(ticket);
        when(users.idOf("tech-1@uvs.example")).thenReturn("tech-1");

        service.close("k-1", "tech-1@uvs.example", new CloseTicketRequest("done"));

        verify(tickets).findByIdForUpdate("k-1");
    }

    @Test
    @DisplayName("A technician's work list holds their assigned tickets, as the repository orders them")
    void testWorkList() {
        MaintenanceTicket ticket = stored("k-1");
        ticket.assignTo("tech-1");
        when(users.idOf("bruno@uvs.example")).thenReturn("tech-1");
        when(tickets.findByAssignedTechnicianIdAndStatusOrderByDeadlineAscIdAsc("tech-1", TicketStatus.ASSIGNED))
            .thenReturn(List.of(ticket));

        assertThat(service.workList("bruno@uvs.example")).extracting(TicketResponse::id).containsExactly("k-1");
        assertThat(service.get("k-1").id()).isEqualTo("k-1");
    }

    @Test
    @DisplayName("No ticket is saved when the fleet refuses it, e.g. for a retired bike")
    void testRefusedByTheFleet() {
        when(bikes.ticketOpened("b-1")).thenThrow(new BusinessRuleViolationException("bike is retired"));

        assertThatThrownBy(() -> service.open(new OpenTicketRequest("b-1", TicketSeverity.HIGH, null)))
            .hasMessage("bike is retired");
        verify(tickets, never()).save(any());
    }

    @Test
    @DisplayName("Closing a ticket that left the bike in service does not put the bike back into service (SCRUM-75)")
    void testCloseReportThatLeftTheBike() {
        MaintenanceTicket ticket = MaintenanceTicket.reported("k-9", "b-1", "u-1", ProblemCategory.TYRE, null,
            TicketSeverity.NORMAL, NOW, Duration.ofHours(48), false);
        ticket.assignTo("tech-1");
        when(tickets.findById("k-9")).thenReturn(Optional.of(ticket));
        when(tickets.findByIdForUpdate("k-9")).thenReturn(Optional.of(ticket));
        when(tickets.save(ticket)).thenReturn(ticket);
        when(users.idOf("tech@uvs.example")).thenReturn("tech-1");

        service.close("k-9", "tech@uvs.example", new CloseTicketRequest("tyre pumped"));

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.CLOSED);
        verify(bikes, never()).ticketClosed(any());
    }

    @Test
    @DisplayName("The operator's queue puts BREACHED, then AT_RISK, then ON_TRACK tickets first, each by deadline (BR-30)")
    void testQueue() {
        // At NOW (10:00): due 09:00 is BREACHED, due 11:00 of a HIGH ticket is AT_RISK, due 2 days later is ON_TRACK.
        MaintenanceTicket onTrack = MaintenanceTicket.open("k-1", "b-1", TicketSeverity.NORMAL, null,
            NOW.minus(Duration.ofHours(1)), Duration.ofHours(48));
        MaintenanceTicket atRisk = MaintenanceTicket.open("k-2", "b-2", TicketSeverity.HIGH, null,
            NOW.minus(Duration.ofHours(7)), Duration.ofHours(8));
        MaintenanceTicket breached = MaintenanceTicket.open("k-3", "b-3", TicketSeverity.HIGH, null,
            NOW.minus(Duration.ofHours(9)), Duration.ofHours(8));
        MaintenanceTicket breachedLater = MaintenanceTicket.open("k-4", "b-4", TicketSeverity.HIGH, null,
            NOW.minus(Duration.ofHours(8).plusMinutes(30)), Duration.ofHours(8));
        when(tickets.findByStatusNot(TicketStatus.CLOSED)).thenReturn(List.of(onTrack, breachedLater, atRisk, breached));

        assertThat(service.queue()).extracting(TicketResponse::id, TicketResponse::sla).containsExactly(
            tuple("k-3", SlaFlag.BREACHED), tuple("k-4", SlaFlag.BREACHED), tuple("k-2", SlaFlag.AT_RISK),
            tuple("k-1", SlaFlag.ON_TRACK));
    }
}
