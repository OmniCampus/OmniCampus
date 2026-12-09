package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.maintenance.application.FaultRules;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;

class FaultRulesTest {

    private final FaultRules rules = new FaultRules(List.of("BRAKE", "LOCK"));

    @ParameterizedTest(name = "fault {0} -> {1}")
    @DisplayName("Brakes and lock open a HIGH ticket; every other code opens a NORMAL one (BR-29)")
    @CsvSource({
        "BRAKE, HIGH",
        "LOCK, HIGH",
        "BATTERY, NORMAL",
        "MOTOR, NORMAL",
        "GEARBOX, NORMAL",
        "BRAKES, NORMAL"
    })
    void testSeverityOfFaultCode(String code, TicketSeverity expected) {
        assertThat(rules.severityOf(code)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "fault {0} -> HIGH")
    @DisplayName("The fault codes are matched without case (BR-29)")
    @CsvSource({"brake", "Brake", "LOCK", "lock"})
    void testCaseInsensitive(String code) {
        assertThat(rules.severityOf(code)).isEqualTo(TicketSeverity.HIGH);
    }

    @Test
    @DisplayName("The HIGH codes are configuration, not literals of the code (BR-33 in time)")
    void testConfiguredCodes() {
        assertThat(new FaultRules(List.of()).severityOf("BRAKE")).isEqualTo(TicketSeverity.NORMAL);
        assertThat(new FaultRules(List.of("BATTERY")).severityOf("BATTERY")).isEqualTo(TicketSeverity.HIGH);
    }
}
