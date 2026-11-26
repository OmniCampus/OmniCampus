package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.dto.TerminalRequest;
import pt.ua.tqs.omnicampus.dto.TerminalResponse;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;
import pt.ua.tqs.omnicampus.service.TerminalService;

class TerminalServiceTest {

    private final TerminalRepository repository = mock(TerminalRepository.class);
    private final BikeRepository bikes = mock(BikeRepository.class);
    private static final Instant NOW = Instant.parse("2026-11-26T10:00:00Z");
    private final TerminalService service = new TerminalService(repository, bikes, Clock.fixed(NOW, ZoneOffset.UTC),
        Duration.ofMinutes(5));
    private final TerminalRequest request = new TerminalRequest("Library", 5, 40.6, -8.6);

    @Test
    @DisplayName("A name-index violation on insert is a 409")
    void testNameRaceIsConflict() {
        when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("x",
            new RuntimeException("duplicate key value violates unique constraint \"uq_terminals_name\"")));

        assertThatThrownBy(() -> service.register(request))
            .isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    @DisplayName("Any other integrity violation is not disguised as a name conflict")
    void testOtherViolationIsRethrown() {
        when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("x",
            new RuntimeException("null value in column \"latitude\" violates not-null constraint")));

        assertThatThrownBy(() -> service.register(request)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest(name = "{0} bikes docked -> deactivated={1}")
    @DisplayName("A terminal holding bikes cannot be deactivated (BR-27)")
    @CsvSource({"0, true", "1, false", "3, false"})
    void testDeactivate(long docked, boolean deactivated) {
        Terminal terminal = new Terminal("t-1", "Library", 12, 40.6, -8.6);
        when(repository.findByIdForUpdate("t-1")).thenReturn(Optional.of(terminal));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(bikes.countByTerminalId("t-1")).thenReturn(docked);

        if (deactivated) {
            assertThat(service.deactivate("t-1").active()).isFalse();
        } else {
            assertThatThrownBy(() -> service.deactivate("t-1"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("terminal still holds bikes");
            verify(repository, never()).save(any());
        }
    }

    /** A docked bike that reported a minute ago, so only its state and pool decide (BR-04). */
    private Bike docked(String id, BikeType type, BikeUsage usage, BikeState state, Terminal terminal) {
        Bike bike = Bike.register(id, id, type, usage, terminal);
        ReflectionTestUtils.setField(bike, "state", state);
        ReflectionTestUtils.setField(bike, "lastTelemetryAt", NOW.minus(Duration.ofMinutes(1)));
        return bike;
    }

    /** An AVAILABLE short-use bike whose last telemetry is too old to count (BR-04, SCRUM-81). */
    private Bike stale(String id, Terminal terminal) {
        Bike bike = docked(id, BikeType.E_BIKE, BikeUsage.SHORT, BikeState.AVAILABLE, terminal);
        ReflectionTestUtils.setField(bike, "lastTelemetryAt", NOW.minus(Duration.ofMinutes(6)));
        return bike;
    }

    private void fleet() {
        Terminal library = new Terminal("t-1", "Library", 12, 40.6, -8.6);
        Terminal residences = new Terminal("t-2", "Residences", 6, 40.6, -8.6);
        when(repository.findAll()).thenReturn(List.of(library, residences));
        when(bikes.findByTerminalIsNotNull()).thenReturn(List.of(
            docked("b-1", BikeType.E_BIKE, BikeUsage.SHORT, BikeState.AVAILABLE, library),
            docked("b-2", BikeType.E_BIKE, BikeUsage.SHORT, BikeState.AVAILABLE, library),
            docked("b-3", BikeType.CARGO_BIKE, BikeUsage.SHORT, BikeState.AVAILABLE, library),
            docked("b-4", BikeType.E_BIKE, BikeUsage.SHORT, BikeState.MAINTENANCE, library),
            docked("b-5", BikeType.E_BIKE, BikeUsage.PLAN, BikeState.AVAILABLE, library),
            stale("b-6", library)));
    }

    @Test
    @DisplayName("Each terminal shows its free docks and its available bikes per type")
    void testAvailabilityPerTerminal() {
        fleet();

        List<TerminalResponse> terminals = service.list(null);

        TerminalResponse library = terminals.get(0);
        assertThat(library.freeDocks()).isEqualTo(12 - 6);
        assertThat(library.availableBikes()).isEqualTo(3);
        assertThat(library.availableByType()).containsExactly(
            entry(BikeType.E_BIKE, 2L), entry(BikeType.CARGO_BIKE, 1L), entry(BikeType.ADAPTED_BIKE, 0L));

        TerminalResponse residences = terminals.get(1);
        assertThat(residences.freeDocks()).isEqualTo(6);
        assertThat(residences.availableBikes()).isZero();
    }

    @ParameterizedTest(name = "type={0} -> {1} available at Library")
    @DisplayName("Filtering by type counts only the available bikes of that type")
    @CsvSource({"E_BIKE, 2", "CARGO_BIKE, 1", "ADAPTED_BIKE, 0"})
    void testFilterByType(BikeType type, long expected) {
        fleet();

        assertThat(service.list(type).get(0).availableBikes()).isEqualTo(expected);
    }
}
