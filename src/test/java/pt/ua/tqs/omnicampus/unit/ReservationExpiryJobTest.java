package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;

import pt.ua.tqs.omnicampus.service.ReservationExpiryJob;
import pt.ua.tqs.omnicampus.service.ReservationService;

/** The no-show check (SCRUM-48, BR-09): one reservation that fails never stops the others. */
class ReservationExpiryJobTest {

    private final ReservationService reservations = mock(ReservationService.class);
    private final ReservationExpiryJob job = new ReservationExpiryJob(reservations);

    @Test
    @DisplayName("Each overdue reservation expires on its own; the count leaves out those already started")
    void testExpiresEach() {
        when(reservations.overdueNoShows()).thenReturn(List.of("r-1", "r-2"));
        when(reservations.expireNoShow("r-1")).thenReturn(true);
        when(reservations.expireNoShow("r-2")).thenReturn(false);

        assertThat(job.expireNoShows()).isEqualTo(1);
    }

    @Test
    @DisplayName("A reservation that fails to expire is left for the next run, and the others still expire")
    void testFailureIsIsolated() {
        when(reservations.overdueNoShows()).thenReturn(List.of("r-1", "r-2", "r-3"));
        when(reservations.expireNoShow("r-1")).thenThrow(new IllegalStateException("bike is not reserved"));
        when(reservations.expireNoShow("r-2")).thenThrow(new OptimisticLockingFailureException("bike changed"));
        when(reservations.expireNoShow("r-3")).thenReturn(true);

        assertThat(job.expireNoShows()).isEqualTo(1);
        verify(reservations).expireNoShow("r-3");
    }
}
