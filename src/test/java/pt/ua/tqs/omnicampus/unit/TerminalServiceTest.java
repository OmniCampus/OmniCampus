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
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.domain.TerminalNameInUseException;
import pt.ua.tqs.omnicampus.domain.TerminalNotEmptyException;
import pt.ua.tqs.omnicampus.domain.TerminalNotFoundException;
import pt.ua.tqs.omnicampus.dto.TerminalRequest;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;
import pt.ua.tqs.omnicampus.service.TerminalService;

class TerminalServiceTest {

    private final TerminalRepository repository = mock(TerminalRepository.class);
    private final TerminalService service = new TerminalService(repository);
    private final TerminalRequest request = new TerminalRequest("Library", 5, 40.6, -8.6);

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

    private static void assertDomainFailure(Runnable call, Class<? extends RuntimeException> type, String reason) {
        assertThatThrownBy(call::run).isInstanceOf(type).hasMessage(reason);
    }

    @Test
    @DisplayName("A name already in use, ignoring case and surrounding spaces, is rejected before inserting")
    void testDuplicateNameRejected() {
        when(repository.existsByNameIgnoreCase("Library")).thenReturn(true);

        assertDomainFailure(() -> service.register(new TerminalRequest("  Library ", 5, 40.6, -8.6)),
            TerminalNameInUseException.class, "terminal name already in use");
        verify(repository, never()).saveAndFlush(any());
    }

    @ParameterizedTest(name = "bikes={0}")
    @DisplayName("A terminal holding at least one bike cannot be deactivated")
    @ValueSource(ints = {1, 12})
    void testDeactivateWithBikesRejected(int bikes) {
        Terminal terminal = new Terminal("t-1", "Library", 12, 40.6, -8.6);
        terminal.setBikeCount(bikes);
        when(repository.deactivateIfEmpty("t-1")).thenReturn(0);
        when(repository.findById("t-1")).thenReturn(Optional.of(terminal));

        assertDomainFailure(() -> service.deactivate("t-1"), TerminalNotEmptyException.class,
            "terminal still holds bikes");
        assertThat(terminal.isActive()).isTrue();
    }

    @Test
    @DisplayName("A terminal holding no bikes is deactivated")
    void testDeactivateEmpty() {
        Terminal terminal = new Terminal("t-1", "Library", 12, 40.6, -8.6);
        terminal.setActive(false); // as reloaded after the conditional update
        when(repository.deactivateIfEmpty("t-1")).thenReturn(1);
        when(repository.findById("t-1")).thenReturn(Optional.of(terminal));

        assertThat(service.deactivate("t-1").active()).isFalse();
    }

    @Test
    @DisplayName("Deactivating a terminal that does not exist reports it as missing")
    void testDeactivateUnknown() {
        when(repository.deactivateIfEmpty("missing")).thenReturn(0);
        when(repository.findById("missing")).thenReturn(Optional.empty());

        assertDomainFailure(() -> service.deactivate("missing"), TerminalNotFoundException.class, "terminal not found");
    }

    @Test
    @DisplayName("End users get active terminals only; staff also get deactivated ones")
    void testListVisibility() {
        Terminal terminal = new Terminal("t-1", "Library", 5, 40.6, -8.6);
        when(repository.findByActiveTrue()).thenReturn(List.of(terminal));
        when(repository.findAll()).thenReturn(List.of(terminal));

        assertThat(service.list(auth("ROLE_END_USER"))).hasSize(1);
        verify(repository).findByActiveTrue();
        assertThat(service.list(auth("ROLE_OPERATOR"))).hasSize(1);
        verify(repository).findAll();
    }

    private static Authentication auth(String authority) {
        return new UsernamePasswordAuthenticationToken("user@uvs.example", null,
            List.of(new SimpleGrantedAuthority(authority)));
    }
}
