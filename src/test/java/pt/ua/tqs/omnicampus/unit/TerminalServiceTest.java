package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.NearbyTerminal;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.domain.TerminalFullException;
import pt.ua.tqs.omnicampus.domain.TerminalNameInUseException;
import pt.ua.tqs.omnicampus.domain.TerminalNotEmptyException;
import pt.ua.tqs.omnicampus.domain.TerminalNotFoundException;
import pt.ua.tqs.omnicampus.dto.TerminalRequest;
import pt.ua.tqs.omnicampus.dto.TerminalResponse;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.TerminalBikeCount;
import pt.ua.tqs.omnicampus.repository.TerminalOccupancy;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;
import pt.ua.tqs.omnicampus.service.AvailabilityRules;
import pt.ua.tqs.omnicampus.service.TerminalService;

class TerminalServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-26T10:00:00Z");
    /** BR-04: telemetry is fresh while it is less than 5 minutes old. */
    private static final Instant FRESH_SINCE = NOW.minus(Duration.ofMinutes(5));
    private static final Authentication END_USER = auth("ROLE_END_USER");

    private final TerminalRepository repository = mock(TerminalRepository.class);
    private final BikeRepository bikes = mock(BikeRepository.class);
    private final TerminalService service = new TerminalService(repository, bikes, Clock.fixed(NOW, ZoneOffset.UTC),
        new AvailabilityRules(Duration.ofMinutes(5), 20));
    private final TerminalRequest request = new TerminalRequest("Library", 5, 40.6, -8.6);

    private static void assertDomainFailure(Runnable call, Class<? extends RuntimeException> type, String reason) {
        assertThatThrownBy(call::run).isInstanceOf(type).hasMessage(reason);
    }

    private static Authentication auth(String authority) {
        return new UsernamePasswordAuthenticationToken("user@uvs.example", null,
            List.of(new SimpleGrantedAuthority(authority)));
    }

    @Test
    @DisplayName("A name-index violation on insert is a 409")
    void testNameRaceIsConflict() {
        when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("x",
            new RuntimeException("duplicate key value violates unique constraint \"uq_terminals_name\"")));

        assertThatThrownBy(() -> service.register(request)).isInstanceOf(TerminalNameInUseException.class);
    }

    @Test
    @DisplayName("Any other integrity violation is not disguised as a name conflict")
    void testOtherViolationIsRethrown() {
        when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("x",
            new RuntimeException("null value in column \"latitude\" violates not-null constraint")));

        assertThatThrownBy(() -> service.register(request)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("A name already in use, ignoring case and surrounding spaces, is rejected before inserting")
    void testDuplicateNameRejected() {
        when(repository.existsByNameIgnoreCase("Library")).thenReturn(true);

        assertDomainFailure(() -> service.register(new TerminalRequest("  Library ", 5, 40.6, -8.6)),
            TerminalNameInUseException.class, "terminal name already in use");
        verify(repository, never()).saveAndFlush(any());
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
            assertDomainFailure(() -> service.deactivate("t-1"), TerminalNotEmptyException.class,
                "terminal still holds bikes");
            assertThat(terminal.isActive()).isTrue();
            verify(repository, never()).save(any());
        }
    }

    @Test
    @DisplayName("Deactivating a terminal that does not exist reports it as missing")
    void testDeactivateUnknown() {
        when(repository.findByIdForUpdate("missing")).thenReturn(Optional.empty());

        assertDomainFailure(() -> service.deactivate("missing"), TerminalNotFoundException.class, "terminal not found");
    }

    /** The counts the database returns for the bikes AVAILABLE, short-use, with fresh telemetry and enough battery (BR-04). */
    private void fleet() {
        Terminal library = new Terminal("t-1", "Library", 12, 40.6, -8.6);
        Terminal residences = new Terminal("t-2", "Residences", 6, 40.6, -8.6);
        when(repository.findByActiveTrue()).thenReturn(List.of(library, residences));
        // Library: 3 e-bikes docked (2 available), 1 cargo bike (available), 1 adapted bike (not available).
        when(bikes.countDockedByTerminalAndType(BikeState.AVAILABLE, BikeUsage.SHORT, FRESH_SINCE, 20)).thenReturn(List.of(
            new TerminalBikeCount("t-1", BikeType.E_BIKE, 3L, 2L),
            new TerminalBikeCount("t-1", BikeType.CARGO_BIKE, 1L, 1L),
            new TerminalBikeCount("t-1", BikeType.ADAPTED_BIKE, 1L, 0L)));
    }

    @Test
    @DisplayName("Each terminal shows its free docks and its available bikes per type, counting fresh telemetry only")
    void testAvailabilityPerTerminal() {
        fleet();

        List<TerminalResponse> terminals = service.list(END_USER, null);

        TerminalResponse library = terminals.get(0);
        assertThat(library.freeDocks()).isEqualTo(12 - 5);
        assertThat(library.availableBikes()).isEqualTo(3);
        assertThat(library.availableByType()).containsExactly(
            entry(BikeType.E_BIKE, 2L), entry(BikeType.CARGO_BIKE, 1L), entry(BikeType.ADAPTED_BIKE, 0L));

        TerminalResponse residences = terminals.get(1);
        assertThat(residences.freeDocks()).isEqualTo(6);
        assertThat(residences.availableBikes()).isZero();
        verify(bikes).countDockedByTerminalAndType(BikeState.AVAILABLE, BikeUsage.SHORT, FRESH_SINCE, 20);
    }

    @ParameterizedTest(name = "type={0} -> {1} available at Library")
    @DisplayName("Filtering by type counts only the available bikes of that type")
    @CsvSource({"E_BIKE, 2", "CARGO_BIKE, 1", "ADAPTED_BIKE, 0"})
    void testFilterByType(BikeType type, long expected) {
        fleet();

        assertThat(service.list(END_USER, type).get(0).availableBikes()).isEqualTo(expected);
    }

    @Test
    @DisplayName("End users get only active terminals; operators and admins also get deactivated ones")
    void testListVisibility() {
        Terminal active = new Terminal("t-1", "Library", 12, 40.6, -8.6);
        Terminal inactive = new Terminal("t-2", "Old Library", 12, 40.6, -8.6);
        inactive.setActive(false);
        when(repository.findByActiveTrue()).thenReturn(List.of(active));
        when(repository.findAll()).thenReturn(List.of(active, inactive));

        assertThat(service.list(END_USER, null)).extracting("id").containsExactly("t-1");
        assertThat(service.list(auth("ROLE_OPERATOR"), null)).extracting("id").containsExactly("t-1", "t-2");
        assertThat(service.list(auth("ROLE_ADMIN"), null)).extracting("id").containsExactly("t-1", "t-2");
    }

    // ---- docking at the end of a ride (SCRUM-47, BR-05)

    @Test
    @DisplayName("A bike is docked only at an active terminal with a free dock (BR-05)")
    void testDockingTerminal() {
        Terminal engineering = new Terminal("t-2", "Engineering", 2, 40.632, -8.657);
        Terminal closed = new Terminal("t-3", "Closed", 2, 40.632, -8.657);
        closed.setActive(false);
        when(repository.findByIdForUpdate("t-2")).thenReturn(Optional.of(engineering));
        when(repository.findByIdForUpdate("t-3")).thenReturn(Optional.of(closed));
        when(bikes.countByTerminalId("t-2")).thenReturn(1L);

        assertThat(service.dockingTerminal("t-2")).isSameAs(engineering);
        assertDomainFailure(() -> service.dockingTerminal("t-3"), BusinessRuleViolationException.class,
            "terminal is not active");
        assertDomainFailure(() -> service.dockingTerminal("t-9"), TerminalNotFoundException.class, "terminal not found");
    }

    @Test
    @DisplayName("A full terminal is refused with the 3 nearest active terminals that have a free dock, nearest first")
    void testFullTerminalOffersTheNearest() {
        Terminal full = new Terminal("t-0", "Engineering", 2, 40.6300, -8.6590);
        when(repository.findByIdForUpdate("t-0")).thenReturn(Optional.of(full));
        when(bikes.countByTerminalId("t-0")).thenReturn(2L);
        when(repository.findByActiveTrue()).thenReturn(List.of(full,
            new Terminal("t-far", "Far", 5, 40.6400, -8.6590),
            new Terminal("t-near", "Near", 5, 40.6310, -8.6590),
            new Terminal("t-mid", "Middle", 5, 40.6350, -8.6590),
            new Terminal("t-busy", "Busy", 1, 40.6301, -8.6590),
            new Terminal("t-next", "Next", 5, 40.6320, -8.6590)));
        when(bikes.countDockedByTerminal()).thenReturn(List.of(new TerminalOccupancy("t-0", 2L),
            new TerminalOccupancy("t-busy", 1L), new TerminalOccupancy("t-near", 4L)));

        assertThatThrownBy(() -> service.dockingTerminal("t-0"))
            .isInstanceOf(TerminalFullException.class)
            .hasMessage("terminal is full")
            .satisfies(e -> assertThat(((TerminalFullException) e).getNearest())
                .extracting(NearbyTerminal::id, NearbyTerminal::freeDocks)
                .containsExactly(tuple("t-near", 1), tuple("t-next", 5), tuple("t-mid", 5)));
    }
}
