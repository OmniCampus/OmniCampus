package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.maintenance.api.OpenTicketRequest;
import pt.ua.tqs.omnicampus.maintenance.api.TicketResponse;
import pt.ua.tqs.omnicampus.maintenance.application.SlaRules;
import pt.ua.tqs.omnicampus.maintenance.application.TicketService;
import pt.ua.tqs.omnicampus.maintenance.domain.MaintenanceTicket;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketStatus;
import pt.ua.tqs.omnicampus.maintenance.infrastructure.TicketRepository;
import pt.ua.tqs.omnicampus.service.BikeService;

class TicketServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-24T10:00:00Z");

    private final TicketRepository tickets = mock(TicketRepository.class);
    private final BikeService bikes = mock(BikeService.class);
    private final TicketService service = new TicketService(tickets, bikes,
        new SlaRules(Duration.ofHours(8), Duration.ofHours(48)), Clock.fixed(NOW, ZoneOffset.UTC));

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

    @Test
    @DisplayName("No ticket is saved when the fleet refuses it, e.g. for a retired bike")
    void testRefusedByTheFleet() {
        when(bikes.ticketOpened("b-1")).thenThrow(new BusinessRuleViolationException("bike is retired"));

        assertThatThrownBy(() -> service.open(new OpenTicketRequest("b-1", TicketSeverity.HIGH, null)))
            .hasMessage("bike is retired");
        verify(tickets, never()).save(any());
    }
}
