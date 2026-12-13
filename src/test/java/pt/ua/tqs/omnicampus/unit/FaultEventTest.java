package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.domain.FaultEvent;

class FaultEventTest {

    private static final Instant AT = Instant.parse("2026-11-26T10:00:05Z");

    @Test
    @DisplayName("A fault event carries the bike, the time and the code, in upper case as the fleet sends it")
    void testFaultEvent() {
        FaultEvent event = new FaultEvent("UVS-0042", AT, " brake ");

        assertThat(event.frameNumber()).isEqualTo("UVS-0042");
        assertThat(event.timestamp()).isEqualTo(AT);
        assertThat(event.code()).isEqualTo("BRAKE");
    }

    @Test
    @DisplayName("A fault event needs the bike, the time and the code")
    void testRequiredFields() {
        assertThatThrownBy(() -> new FaultEvent(" ", AT, "BRAKE")).hasMessageContaining("bike");
        assertThatThrownBy(() -> new FaultEvent("UVS-0042", null, "BRAKE")).hasMessageContaining("timestamp");
        assertThatThrownBy(() -> new FaultEvent("UVS-0042", AT, " ")).hasMessageContaining("fault code");
    }
}
