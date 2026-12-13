package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.maintenance.application.SlaRules;
import pt.ua.tqs.omnicampus.maintenance.domain.MaintenanceTicket;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketStatus;

class MaintenanceTicketTest {

    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");
    private final SlaRules sla = new SlaRules(Duration.ofHours(8), Duration.ofHours(48), 25);

    @ParameterizedTest(name = "{0} opened at {1} -> due {2}")
    @DisplayName("A ticket is due 8 hours (HIGH) or 48 hours (NORMAL) after it is opened (BR-29)")
    @CsvSource({
        "HIGH, 2026-11-24T10:00, 2026-11-24T18:00",
        "NORMAL, 2026-11-24T10:00, 2026-11-26T10:00",
        "HIGH, 2026-11-24T20:30, 2026-11-25T04:30"
    })
    void testDeadlineFromSeverity(TicketSeverity severity, LocalDateTime opened, LocalDateTime due) {
        Instant openedAt = opened.atZone(CAMPUS).toInstant();

        MaintenanceTicket ticket = MaintenanceTicket.open("k-1", "b-1", severity, "brakes", openedAt, sla.of(severity));

        assertThat(ticket.getDeadline().atZone(CAMPUS).toLocalDateTime()).isEqualTo(due);
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
        assertThat(ticket.getOpenedAt()).isEqualTo(openedAt);
        assertThat(ticket.getBikeId()).isEqualTo("b-1");
        assertThat(ticket.getSeverity()).isEqualTo(severity);
        assertThat(ticket.getDescription()).isEqualTo("brakes");
        assertThat(ticket.getId()).isEqualTo("k-1");
    }

    @Test
    @DisplayName("An SLA must be positive")
    void testPositiveSla() {
        Instant now = Instant.parse("2026-11-24T10:00:00Z");
        assertThatThrownBy(() -> MaintenanceTicket.open("k", "b", TicketSeverity.HIGH, null, now, Duration.ZERO))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("A ticket opened from a fault keeps the code and the severity of the fault (SCRUM-82)")
    void testForFault() {
        Instant openedAt = Instant.parse("2026-11-24T10:00:00Z");

        MaintenanceTicket ticket = MaintenanceTicket.forFault("k-1", "b-1", TicketSeverity.HIGH, "BRAKE", openedAt,
            sla.of(TicketSeverity.HIGH));

        assertThat(ticket.getFaultCode()).isEqualTo("BRAKE");
        assertThat(ticket.getSeverity()).isEqualTo(TicketSeverity.HIGH);
        assertThat(ticket.getDeadline()).isEqualTo(openedAt.plus(Duration.ofHours(8)));
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
    }

    @Test
    @DisplayName("Assigning an open ticket makes it ASSIGNED to that technician; it can be reassigned")
    void testAssign() {
        MaintenanceTicket ticket = MaintenanceTicket.open("k-1", "b-1", TicketSeverity.NORMAL, null,
            Instant.parse("2026-11-24T10:00:00Z"), Duration.ofHours(48));
        assertThat(ticket.getAssignedTechnicianId()).isNull();

        ticket.assignTo("tech-1");
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.ASSIGNED);
        assertThat(ticket.getAssignedTechnicianId()).isEqualTo("tech-1");

        ticket.assignTo("tech-2");
        assertThat(ticket.getAssignedTechnicianId()).isEqualTo("tech-2");
    }
}
