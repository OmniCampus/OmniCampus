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
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.dao.DataIntegrityViolationException;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.NearbyTerminal;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.domain.TerminalFullException;
import pt.ua.tqs.omnicampus.domain.TerminalNameInUseException;
import pt.ua.tqs.omnicampus.domain.TerminalNotEmptyException;
import pt.ua.tqs.omnicampus.domain.TerminalNotFoundException;
import pt.ua.tqs.omnicampus.domain.UserGroup;
import pt.ua.tqs.omnicampus.dto.DockedBikeResponse;
import pt.ua.tqs.omnicampus.dto.TerminalRequest;
import pt.ua.tqs.omnicampus.dto.TerminalResponse;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.TerminalBikeCount;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;
import pt.ua.tqs.omnicampus.service.AvailabilityRules;
import pt.ua.tqs.omnicampus.service.TerminalService;
import pt.ua.tqs.omnicampus.service.UserService;

class TerminalServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-26T10:00:00Z");
    /** BR-04: telemetry is fresh while it is less than 5 minutes old. */
    private static final Instant FRESH_SINCE = NOW.minus(Duration.ofMinutes(5));
    private static final Role END_USER = Role.END_USER;
    private static final String EMAIL = "student@uvs.example";

    private final TerminalRepository repository = mock(TerminalRepository.class);
    private final BikeRepository bikes = mock(BikeRepository.class);
    private final UserService users = mock(UserService.class);
    private final PolicyService policy = mock(PolicyService.class);
    private final TerminalService service = new TerminalService(repository, bikes, Clock.fixed(NOW, ZoneOffset.UTC),
        new AvailabilityRules(Duration.ofMinutes(5), 20), users, policy);
    private final TerminalRequest request = new TerminalRequest("Library", 5, 40.6, -8.6);

    @BeforeEach
    void setUpGroups() {
        when(users.groupOf(EMAIL)).thenReturn(UserGroup.STUDENT);
        when(policy.allowedBikeTypes(any())).thenReturn(EnumSet.allOf(BikeType.class));
        when(policy.terminalAllowedCapacity()).thenReturn(12);
    }

    private static void assertDomainFailure(Runnable call, Class<? extends RuntimeException> type, String reason) {
        assertThatThrownBy(call::run).isInstanceOf(type).hasMessage(reason);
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

    @Test
    @DisplayName("A terminal with more docks than the rule allows is refused before inserting (BR-05)")
    void testRegisterBeyondAllowedCapacity() {
        when(policy.terminalAllowedCapacity()).thenReturn(12);

        assertDomainFailure(() -> service.register(new TerminalRequest("Huge", 13, 40.6, -8.6)),
            BusinessRuleViolationException.class, "terminal exceeds the allowed capacity");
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

        List<TerminalResponse> terminals = service.list(END_USER, EMAIL, null);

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

        assertThat(service.list(END_USER, EMAIL, type).get(0).availableBikes()).isEqualTo(expected);
    }

    @Test
    @DisplayName("A student sees only the bike types allowed for their group and cannot count cargo bikes (BR-04)")
    void testGroupRestriction() {
        fleet();
        when(policy.allowedBikeTypes(UserGroup.STUDENT)).thenReturn(EnumSet.of(BikeType.E_BIKE));

        TerminalResponse library = service.list(END_USER, EMAIL, null).get(0);

        assertThat(library.availableBikes()).isEqualTo(2);
        assertThat(library.availableByType()).containsEntry(BikeType.CARGO_BIKE, 0L);
    }

    @Test
    @DisplayName("The details of a terminal leave out the bike types a student may not use (BR-04)")
    void testDetailsGroupRestriction() {
        Terminal library = new Terminal("t-1", "Library", 12, 40.6, -8.6);
        when(repository.findById("t-1")).thenReturn(Optional.of(library));
        when(bikes.findByTerminalId("t-1")).thenReturn(List.of(
            Bike.register("b-1", "E-1", BikeType.E_BIKE, BikeUsage.SHORT, library),
            Bike.register("b-2", "C-1", BikeType.CARGO_BIKE, BikeUsage.SHORT, library)));
        when(policy.allowedBikeTypes(UserGroup.STUDENT)).thenReturn(EnumSet.of(BikeType.E_BIKE));

        assertThat(service.details(END_USER, EMAIL, "t-1").bikes()).extracting(DockedBikeResponse::id)
            .containsExactly("b-1");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("End users get only active terminals; all staff, technicians and client managers included, get all")
    @EnumSource(value = Role.class, names = "END_USER", mode = EnumSource.Mode.EXCLUDE)
    void testListVisibility(Role staff) {
        Terminal active = new Terminal("t-1", "Library", 12, 40.6, -8.6);
        Terminal inactive = new Terminal("t-2", "Old Library", 12, 40.6, -8.6);
        inactive.setActive(false);
        when(repository.findByActiveTrue()).thenReturn(List.of(active));
        when(repository.findAll()).thenReturn(List.of(active, inactive));

        assertThat(service.list(END_USER, EMAIL, null)).extracting("id").containsExactly("t-1");
        assertThat(service.list(staff, EMAIL, null)).extracting("id").containsExactly("t-1", "t-2");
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

        assertThat(service.dockingTerminal("t-2", EMAIL)).isSameAs(engineering);
        assertDomainFailure(() -> service.dockingTerminal("t-3", EMAIL), BusinessRuleViolationException.class,
            "terminal is not active");
        assertDomainFailure(() -> service.dockingTerminal("t-9", EMAIL), TerminalNotFoundException.class, "terminal not found");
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
        when(bikes.countDockedByTerminalAndType(BikeState.AVAILABLE, BikeUsage.SHORT, FRESH_SINCE, 20)).thenReturn(List.of(
            new TerminalBikeCount("t-0", BikeType.E_BIKE, 2L, 0L), new TerminalBikeCount("t-busy", BikeType.E_BIKE, 1L, 0L),
            new TerminalBikeCount("t-near", BikeType.E_BIKE, 4L, 0L)));

        assertThatThrownBy(() -> service.dockingTerminal("t-0", EMAIL))
            .isInstanceOf(TerminalFullException.class)
            .hasMessage("terminal is full")
            .satisfies(e -> assertThat(((TerminalFullException) e).getNearest())
                .extracting(NearbyTerminal::id, NearbyTerminal::freeDocks)
                .containsExactly(tuple("t-near", 1), tuple("t-next", 5), tuple("t-mid", 5)));
    }
}
