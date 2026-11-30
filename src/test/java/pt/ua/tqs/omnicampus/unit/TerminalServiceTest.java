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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.domain.TerminalNameInUseException;
import pt.ua.tqs.omnicampus.domain.TerminalNotEmptyException;
import pt.ua.tqs.omnicampus.domain.TerminalNotFoundException;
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

    @Test
    @DisplayName("Free docks are the docks minus the bikes docked at the terminal")
    void testFreeDocks() {
        Terminal terminal = new Terminal("t-1", "Library", 12, 40.6, -8.6);
        when(repository.findByActiveTrue()).thenReturn(List.of(terminal));
        when(bikes.countDockedByTerminal()).thenReturn(List.of(new TerminalBikeCount("t-1", 5L)));

        assertThat(service.list(auth("ROLE_END_USER"))).singleElement().extracting("freeDocks").isEqualTo(7);
    }

    @Test
    @DisplayName("End users get only active terminals; operators and admins also get deactivated ones")
    void testListVisibility() {
        Terminal active = new Terminal("t-1", "Library", 12, 40.6, -8.6);
        Terminal inactive = new Terminal("t-2", "Old Library", 12, 40.6, -8.6);
        inactive.setActive(false);
        when(repository.findByActiveTrue()).thenReturn(List.of(active));
        when(repository.findAll()).thenReturn(List.of(active, inactive));

        assertThat(service.list(auth("ROLE_END_USER"))).extracting("id").containsExactly("t-1");
        assertThat(service.list(auth("ROLE_OPERATOR"))).extracting("id").containsExactly("t-1", "t-2");
        assertThat(service.list(auth("ROLE_ADMIN"))).extracting("id").containsExactly("t-1", "t-2");
    }
}
