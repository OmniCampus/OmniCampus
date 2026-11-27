package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.dto.TerminalRequest;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.TerminalBikeCount;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;
import pt.ua.tqs.omnicampus.service.TerminalService;

class TerminalServiceTest {

    private final TerminalRepository repository = mock(TerminalRepository.class);
    private final BikeRepository bikes = mock(BikeRepository.class);
    private final TerminalService service = new TerminalService(repository, bikes);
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

    private static void assertConflict(Runnable call, String reason) {
        assertThatThrownBy(call::run)
            .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(e.getReason()).isEqualTo(reason);
            });
    }

    @Test
    @DisplayName("A name already in use, ignoring case and surrounding spaces, is rejected before inserting")
    void testDuplicateNameRejected() {
        when(repository.existsByNameIgnoreCase("Library")).thenReturn(true);

        assertConflict(() -> service.register(new TerminalRequest("  Library ", 5, 40.6, -8.6)),
            "terminal name already in use");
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
            assertThatThrownBy(() -> service.deactivate("t-1"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("terminal still holds bikes");
            verify(repository, never()).save(any());
        }
    }

    @Test
    @DisplayName("Free docks are the docks minus the bikes docked at the terminal")
    void testFreeDocks() {
        Terminal terminal = new Terminal("t-1", "Library", 12, 40.6, -8.6);
        when(repository.findByActiveTrue()).thenReturn(List.of(terminal));
        when(bikes.countDockedByTerminal()).thenReturn(List.of(new TerminalBikeCount("t-1", 5L)));

        assertThat(service.list(false)).singleElement().extracting("freeDocks").isEqualTo(7);
    }

    @Test
    @DisplayName("End users get only active terminals; staff also get deactivated ones")
    void testListVisibility() {
        Terminal active = new Terminal("t-1", "Library", 12, 40.6, -8.6);
        Terminal inactive = new Terminal("t-2", "Old Library", 12, 40.6, -8.6);
        inactive.setActive(false);
        when(repository.findByActiveTrue()).thenReturn(List.of(active));
        when(repository.findAll()).thenReturn(List.of(active, inactive));

        assertThat(service.list(false)).extracting("id").containsExactly("t-1");
        assertThat(service.list(true)).extracting("id").containsExactly("t-1", "t-2");
    }

    @Test
    @DisplayName("Deactivating an unknown terminal is reported as not found")
    void testDeactivateUnknown() {
        when(repository.findByIdForUpdate("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deactivate("nope"))
            .isInstanceOf(ResourceNotFoundException.class)
            .hasMessage("terminal not found");
    }
}
