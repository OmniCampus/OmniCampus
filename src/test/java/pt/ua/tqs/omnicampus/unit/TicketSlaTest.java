package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.maintenance.domain.MaintenanceTicket;
import pt.ua.tqs.omnicampus.maintenance.domain.SlaFlag;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;

/** BR-30: a ticket with less than 25 % of its SLA time left is AT_RISK; past its deadline it is BREACHED, for good. */
class TicketSlaTest {

    /** A HIGH ticket opened at 10:00 is due at 18:00; 25 % of its 8 hours is 2 hours, so it is at risk after 16:00. */
    private static final Instant OPENED = Instant.parse("2026-12-14T10:00:00Z");
    private static final int AT_RISK_PERCENT = 25;

    private static MaintenanceTicket highTicket() {
        return MaintenanceTicket.open("k-1", "b-1", TicketSeverity.HIGH, "brakes", OPENED, Duration.ofHours(8));
    }

    @ParameterizedTest(name = "at {0} -> {1}")
    @DisplayName("An open ticket is ON_TRACK with 25 % or more of its SLA left, AT_RISK below it, BREACHED past the deadline")
    @CsvSource({
        "2026-12-14T10:00:00Z, ON_TRACK",
        "2026-12-14T16:00:00Z, ON_TRACK",
        "2026-12-14T16:00:01Z, AT_RISK",
        "2026-12-14T18:00:00Z, AT_RISK",
        "2026-12-14T18:00:01Z, BREACHED"
    })
    void testOpenTicket(Instant now, SlaFlag flag) {
        assertThat(highTicket().slaFlag(now, AT_RISK_PERCENT)).isEqualTo(flag);
    }

    @ParameterizedTest(name = "closed at {0}, read at {1} -> {2}")
    @DisplayName("A closed ticket keeps the flag of its closing, however late it is read: the same shares and deadline apply")
    @CsvSource({
        "2026-12-14T16:00:00Z, 2026-12-15T09:00:00Z, ON_TRACK",
        "2026-12-14T16:00:01Z, 2026-12-15T09:00:00Z, AT_RISK",
        "2026-12-14T18:00:00Z, 2026-12-15T09:00:00Z, AT_RISK",
        "2026-12-14T18:00:01Z, 2026-12-14T18:00:01Z, BREACHED",
        "2026-12-14T19:00:00Z, 2026-12-20T09:00:00Z, BREACHED"
    })
    void testClosedTicket(Instant closedAt, Instant now, SlaFlag flag) {
        MaintenanceTicket ticket = highTicket();
        ticket.assignTo("tech-1");
        ticket.close("tech-1", "brakes adjusted", closedAt);

        assertThat(ticket.slaFlag(now, AT_RISK_PERCENT)).isEqualTo(flag);
    }

    @ParameterizedTest(name = "{0} % -> at 17:00 {1}")
    @DisplayName("The at-risk share is a rule value: at 17:00, with 1 hour of 8 left, a 10 % share is ON_TRACK")
    @CsvSource({"25, AT_RISK", "10, ON_TRACK"})
    void testConfiguredShare(int percent, SlaFlag flag) {
        assertThat(highTicket().slaFlag(Instant.parse("2026-12-14T17:00:00Z"), percent)).isEqualTo(flag);
    }
}
