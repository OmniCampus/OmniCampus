package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.ApplicationEventPublisher;

import pt.ua.tqs.omnicampus.analytics.application.TelemetryLag;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.FaultEvent;
import pt.ua.tqs.omnicampus.domain.TelemetryOutcome;
import pt.ua.tqs.omnicampus.domain.TelemetryReading;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.domain.VehicleFaultReported;
import pt.ua.tqs.omnicampus.dto.TelemetryStatsResponse;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.BikeTelemetryState;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;
import pt.ua.tqs.omnicampus.service.TelemetryService;

class TelemetryServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-26T10:00:00Z");
    private static final Terminal LIBRARY = new Terminal("t-1", "Library", 12, 40.631, -8.659);

    private final BikeRepository bikes = mock(BikeRepository.class);
    private final TerminalRepository terminals = mock(TerminalRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final TelemetryLag lag = mock(TelemetryLag.class);
    private final TelemetryService service = new TelemetryService(bikes, terminals, events,
        Clock.fixed(NOW, ZoneOffset.UTC), lag);

    private static TelemetryReading docked(String frame, Instant at) {
        return new TelemetryReading(frame, at, 64, true, 40.631, -8.659, "t-1", true);
    }

    private void registered(String frame, String id) {
        when(bikes.findTelemetryStateByFrameNumber(frame))
            .thenReturn(Optional.of(new BikeTelemetryState(id, "t-1", 64, NOW.minusSeconds(600), BikeState.AVAILABLE)));
    }

    @Test
    @DisplayName("A reading of a registered bike is stored as its last known state, at its terminal")
    void testApplied() {
        registered("UVS-0042", "b-1");
        when(terminals.findById("t-1")).thenReturn(Optional.of(LIBRARY));
        when(bikes.applyTelemetry("b-1", 64, true, 40.631, -8.659, true, LIBRARY, NOW, NOW.minusSeconds(600)))
            .thenReturn(1);

        assertThat(service.accept(docked("UVS-0042", NOW))).isEqualTo(TelemetryOutcome.APPLIED);
        assertThat(service.stats().applied()).isEqualTo(1);
    }

    @Test
    @DisplayName("Frame numbers are matched as registered: trimmed and upper case (BR-27)")
    void testFrameNumberNormalised() {
        registered("UVS-0042", "b-1");
        when(terminals.findById("t-1")).thenReturn(Optional.of(LIBRARY));
        when(bikes.applyTelemetry(eq("b-1"), anyInt(), anyBoolean(), any(), any(), anyBoolean(), any(), any(), any()))
            .thenReturn(1);

        assertThat(service.accept(docked(" uvs-0042 ", NOW))).isEqualTo(TelemetryOutcome.APPLIED);
    }

    @Test
    @DisplayName("A riding bike is stored without a terminal")
    void testRidingWithoutTerminal() {
        registered("UVS-0042", "b-1");
        when(bikes.applyTelemetry("b-1", 58, false, 40.632, -8.658, false, null, NOW, null)).thenReturn(1);

        TelemetryReading riding = new TelemetryReading("UVS-0042", NOW, 58, false, 40.632, -8.658, null, false);

        assertThat(service.accept(riding)).isEqualTo(TelemetryOutcome.APPLIED);
        verify(terminals, never()).findById(anyString());
    }

    @Test
    @DisplayName("A docked reading with a higher battery restarts the charging watch of the dock (BR-10)")
    void testBatteryRoseRestartsTheWatch() {
        registered("UVS-0042", "b-1");
        when(terminals.findById("t-1")).thenReturn(Optional.of(LIBRARY));
        TelemetryReading higher = new TelemetryReading("UVS-0042", NOW, 70, true, 40.631, -8.659, "t-1", true);
        when(bikes.applyTelemetry("b-1", 70, true, 40.631, -8.659, true, LIBRARY, NOW, NOW)).thenReturn(1);

        assertThat(service.accept(higher)).isEqualTo(TelemetryOutcome.APPLIED);
    }

    @Test
    @DisplayName("A reading of an unregistered bike is discarded and counted (BR-32)")
    void testUnknownBike() {
        when(bikes.findTelemetryStateByFrameNumber("GHOST")).thenReturn(Optional.empty());

        assertThat(service.accept(docked("GHOST", NOW))).isEqualTo(TelemetryOutcome.UNKNOWN_BIKE);
        assertThat(service.stats().discarded()).contains(entry(TelemetryOutcome.UNKNOWN_BIKE, 1L));
        verify(bikes, never()).applyTelemetry(any(), anyInt(), anyBoolean(), any(), any(), anyBoolean(), any(), any(), any());
    }

    @Test
    @DisplayName("A reading at an unknown terminal is invalid (BR-32)")
    void testUnknownTerminal() {
        registered("UVS-0042", "b-1");
        when(terminals.findById("t-1")).thenReturn(Optional.empty());

        assertThat(service.accept(docked("UVS-0042", NOW))).isEqualTo(TelemetryOutcome.INVALID);
        verify(bikes, never()).applyTelemetry(any(), anyInt(), anyBoolean(), any(), any(), anyBoolean(), any(), any(), any());
    }

    @Test
    @DisplayName("A reading the store did not apply was not newer than the last one: out of order (BR-32)")
    void testOutOfOrder() {
        registered("UVS-0042", "b-1");
        when(terminals.findById("t-1")).thenReturn(Optional.of(LIBRARY));
        when(bikes.applyTelemetry(eq("b-1"), anyInt(), anyBoolean(), any(), any(), anyBoolean(), any(), any(), any()))
            .thenReturn(0);

        assertThat(service.accept(docked("UVS-0042", NOW.minusSeconds(20)))).isEqualTo(TelemetryOutcome.OUT_OF_ORDER);
        assertThat(service.stats().discarded()).contains(entry(TelemetryOutcome.OUT_OF_ORDER, 1L));
    }

    @ParameterizedTest(name = "{0} s ahead -> {1}")
    @DisplayName("A reading up to 1 minute ahead of the clock is accepted; further ahead it is invalid")
    @CsvSource({"0, APPLIED", "60, APPLIED", "61, INVALID", "3600, INVALID"})
    void testClockSkew(long secondsAhead, TelemetryOutcome expected) {
        registered("UVS-0042", "b-1");
        when(terminals.findById("t-1")).thenReturn(Optional.of(LIBRARY));
        when(bikes.applyTelemetry(eq("b-1"), anyInt(), anyBoolean(), any(), any(), anyBoolean(), any(), any(), any()))
            .thenReturn(1);

        assertThat(service.accept(docked("UVS-0042", NOW.plusSeconds(secondsAhead)))).isEqualTo(expected);
    }

    @Test
    @DisplayName("Readings are stored at microsecond precision, as the database keeps them")
    void testMicrosecondPrecision() {
        registered("UVS-0042", "b-1");
        when(terminals.findById("t-1")).thenReturn(Optional.of(LIBRARY));
        Instant withNanos = NOW.minusSeconds(1).plusNanos(123_456_789);
        when(bikes.applyTelemetry("b-1", 64, true, 40.631, -8.659, true, LIBRARY,
            NOW.minusSeconds(1).plusNanos(123_456_000), NOW.minusSeconds(600))).thenReturn(1);

        assertThat(service.accept(docked("UVS-0042", withNanos))).isEqualTo(TelemetryOutcome.APPLIED);
    }

    @Test
    @DisplayName("Messages an adapter could not read are counted as invalid; the counters start at zero")
    void testCounters() {
        TelemetryStatsResponse empty = service.stats();

        service.rejectInvalid("payload is not valid JSON");
        service.rejectInvalid("battery must be between 0 and 100, got 150");

        assertThat(empty.applied()).isZero();
        assertThat(empty.discarded()).containsOnlyKeys(TelemetryOutcome.UNKNOWN_BIKE, TelemetryOutcome.INVALID,
            TelemetryOutcome.OUT_OF_ORDER).doesNotContainKey(TelemetryOutcome.APPLIED);
        assertThat(service.stats().discarded()).contains(entry(TelemetryOutcome.INVALID, 2L),
            entry(TelemetryOutcome.UNKNOWN_BIKE, 0L));
    }

    @Test
    @DisplayName("A fault event of a registered bike is published for maintenance to open a ticket (SCRUM-82)")
    void testFaultReported() {
        registered("UVS-0042", "b-1");

        assertThat(service.acceptFault(new FaultEvent(" uvs-0042 ", NOW, "brake")))
            .isEqualTo(TelemetryOutcome.APPLIED);
        verify(events).publishEvent(new VehicleFaultReported("b-1", "BRAKE"));
    }

    @Test
    @DisplayName("A fault event of an unregistered bike is discarded and opens no ticket (BR-32)")
    void testFaultOfUnknownBike() {
        when(bikes.findTelemetryStateByFrameNumber("GHOST")).thenReturn(Optional.empty());

        assertThat(service.acceptFault(new FaultEvent("GHOST", NOW, "BRAKE")))
            .isEqualTo(TelemetryOutcome.UNKNOWN_BIKE);
        verify(events, never()).publishEvent(any());
    }

    @Test
    @DisplayName("An applied reading records its lag (SCRUM-85, SLO5); a discarded one does not")
    void testLagRecorded() {
        registered("UVS-0042", "b-1");
        when(terminals.findById("t-1")).thenReturn(Optional.of(LIBRARY));
        when(bikes.applyTelemetry(eq("b-1"), anyInt(), anyBoolean(), any(), any(), anyBoolean(), any(), any(), any()))
            .thenReturn(1);
        Instant at = NOW.minusSeconds(3);

        service.accept(docked("UVS-0042", at));
        service.accept(docked("UVS-9999", at));

        verify(lag, times(1)).record(any(Instant.class));
        verify(lag).record(at);
    }
}
