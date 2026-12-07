package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.domain.TicketAccessDeniedException;
import pt.ua.tqs.omnicampus.maintenance.domain.MaintenanceTicket;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketStatus;

/** Closing a ticket (SCRUM-78, BR-31) and the bike going back into service (BR-26). */
class TicketCloseTest {

    private static final Instant OPENED = Instant.parse("2026-12-07T09:00:00Z");
    private final Terminal workshop = new Terminal("t-1", "Workshop", 12, 40.63, -8.65);

    private static MaintenanceTicket assignedTo(String technicianId) {
        MaintenanceTicket ticket = MaintenanceTicket.open("k-1", "b-1", TicketSeverity.HIGH, "brakes", OPENED,
            Duration.ofHours(8));
        ticket.assignTo(technicianId);
        return ticket;
    }

    private Bike bike(BikeState state, int openTickets) {
        Bike bike = Bike.register("b-1", "UVS-0078", BikeType.E_BIKE, BikeUsage.SHORT, workshop);
        ReflectionTestUtils.setField(bike, "state", state);
        ReflectionTestUtils.setField(bike, "openTickets", openTickets);
        return bike;
    }

    @Test
    @DisplayName("The assigned technician closes the ticket: CLOSED, with the resolution and the time to repair")
    void testClose() {
        MaintenanceTicket ticket = assignedTo("tech-1");
        Instant closed = OPENED.plus(Duration.ofMinutes(185));

        ticket.close("tech-1", "brake pads replaced", closed);

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.CLOSED);
        assertThat(ticket.getResolution()).isEqualTo("brake pads replaced");
        assertThat(ticket.getClosedAt()).isEqualTo(closed);
        assertThat(ticket.timeToRepair()).isEqualTo(Duration.ofMinutes(185));
    }

    @Test
    @DisplayName("Another technician cannot close the ticket, and it stays ASSIGNED (BR-31)")
    void testCloseByAnotherTechnician() {
        MaintenanceTicket ticket = assignedTo("tech-1");

        assertThatThrownBy(() -> ticket.close("tech-2", "done", OPENED.plusSeconds(60)))
            .isInstanceOf(TicketAccessDeniedException.class)
            .hasMessage("only the assigned technician can close the ticket");
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.ASSIGNED);
        assertThat(ticket.getClosedAt()).isNull();
        assertThat(ticket.timeToRepair()).isNull();
    }

    @Test
    @DisplayName("A ticket nobody was assigned to cannot be closed (BR-31)")
    void testCloseUnassigned() {
        MaintenanceTicket ticket = MaintenanceTicket.open("k-1", "b-1", TicketSeverity.NORMAL, null, OPENED,
            Duration.ofHours(48));

        assertThatThrownBy(() -> ticket.close("tech-1", "done", OPENED.plusSeconds(60)))
            .isInstanceOf(TicketAccessDeniedException.class)
            .hasMessage("only the assigned technician can close the ticket");
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
    }

    @Test
    @DisplayName("A closed ticket cannot be closed again nor reassigned")
    void testCloseTwice() {
        MaintenanceTicket ticket = assignedTo("tech-1");
        ticket.close("tech-1", "done", OPENED.plusSeconds(60));

        assertThatThrownBy(() -> ticket.close("tech-1", "again", OPENED.plusSeconds(120)))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("ticket is already closed");
        assertThatThrownBy(() -> ticket.assignTo("tech-2"))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("ticket is already closed");
        assertThat(ticket.getResolution()).isEqualTo("done");
    }

    @ParameterizedTest(name = "{0} with {1} open tickets -> {2}")
    @DisplayName("When a ticket closes, a bike in MAINTENANCE goes back into service only if no other ticket is open")
    @CsvSource({
        "MAINTENANCE, 1, AVAILABLE",
        "MAINTENANCE, 2, MAINTENANCE",
        "IN_USE, 1, IN_USE",
        "RESERVED, 1, RESERVED"
    })
    void testBikeBackInService(BikeState state, int openTickets, BikeState after) {
        Bike bike = bike(state, openTickets);

        bike.ticketClosed();

        assertThat(bike.getState()).isEqualTo(after);
        assertThat(bike.getOpenTickets()).isEqualTo(openTickets - 1);
    }

    @Test
    @DisplayName("A bike without an open ticket has no ticket to close")
    void testNoOpenTicket() {
        Bike bike = bike(BikeState.MAINTENANCE, 0);

        assertThatThrownBy(bike::ticketClosed).isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("bike has no open ticket");
        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);
    }
}
