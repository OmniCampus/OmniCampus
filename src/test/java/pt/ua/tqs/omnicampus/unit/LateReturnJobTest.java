package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.plans.application.LateReturnJob;
import pt.ua.tqs.omnicampus.plans.application.LateReturnService;

/** The late-return fine (SCRUM-58, BR-20): one plan that fails never stops the others. */
class LateReturnJobTest {

    private final LateReturnService lateReturns = mock(LateReturnService.class);
    private final LateReturnJob job = new LateReturnJob(lateReturns);

    @Test
    @DisplayName("Each plan still out is fined on its own; the count leaves out those already back")
    void testFinesEach() {
        when(lateReturns.dueForReturn()).thenReturn(List.of("p-1", "p-2"));
        when(lateReturns.fineLateReturn("p-1")).thenReturn(true);
        when(lateReturns.fineLateReturn("p-2")).thenReturn(false);

        assertThat(job.applyLateReturnFines()).isEqualTo(1);
    }

    @Test
    @DisplayName("A plan that fails to be fined is left for the next run, and the others are still fined")
    void testFailureIsIsolated() {
        when(lateReturns.dueForReturn()).thenReturn(List.of("p-1", "p-2", "p-3"));
        when(lateReturns.fineLateReturn("p-1")).thenThrow(new IllegalStateException("plan closed"));
        when(lateReturns.fineLateReturn("p-2")).thenThrow(new IllegalStateException("fine already paid"));
        when(lateReturns.fineLateReturn("p-3")).thenReturn(true);

        assertThat(job.applyLateReturnFines()).isEqualTo(1);
        verify(lateReturns).fineLateReturn("p-3");
    }
}
