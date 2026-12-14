package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.payments.domain.ContestStatus;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.FineStatus;

/** The contest of a fine (SCRUM-63, BR-24). */
class FineContestTest {

    private static final Instant GIVEN = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant NOW = GIVEN.plus(Duration.ofDays(1));
    private static final Duration WINDOW = Duration.ofDays(7);

    private final Fine fine = Fine.overtime("f-1", "u-1", "r-1", 20, new BigDecimal("1.00"), GIVEN);

    @ParameterizedTest(name = "{0} seconds after the fine -> {1}")
    @DisplayName("A fine can be contested until the last second of its 7 days")
    @CsvSource({"0, true", "604799, true", "604800, true", "604801, false"})
    void testWindow(long secondsAfter, boolean contestable) {
        Instant at = GIVEN.plusSeconds(secondsAfter);

        assertThat(fine.isContestable(at, WINDOW)).isEqualTo(contestable);
        if (contestable) {
            fine.contest("wrong", at, WINDOW);
            assertThat(fine.getStatus()).isEqualTo(FineStatus.CONTESTED);
        } else {
            assertThatThrownBy(() -> fine.contest("wrong", at, WINDOW))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessage("fine can no longer be contested");
            assertThat(fine.getStatus()).isEqualTo(FineStatus.UNPAID);
        }
    }

    @Test
    @DisplayName("A fine under review cannot be paid with the card, and cannot be contested again")
    void testUnderReview() {
        fine.contest("the dock was full", NOW, WINDOW);

        assertThat(fine.isPayableByCard()).isFalse();
        assertThat(fine.getContest().getReason()).isEqualTo("the dock was full");
        assertThatThrownBy(fine::requirePayableByCard).hasMessage("fine is under review");
        assertThatThrownBy(() -> fine.contest("again", NOW, WINDOW)).hasMessage("fine was already contested");
    }

    @Test
    @DisplayName("Accepting the contest of an unpaid fine cancels it: nothing is owed and nothing was taken")
    void testAcceptUnpaid() {
        fine.contest("wrong", NOW, WINDOW);

        fine.acceptContest("you are right", "m-1", NOW);

        assertThat(fine.getStatus()).isEqualTo(FineStatus.CANCELLED);
        assertThat(fine.wasTaken()).isFalse();
        assertThat(fine.getContest().getStatus()).isEqualTo(ContestStatus.ACCEPTED);
        assertThat(fine.getContest().getReply()).isEqualTo("you are right");
        assertThat(fine.getContest().getDecidedBy()).isEqualTo("m-1");
        assertThat(fine.getContest().getDecidedAt()).isEqualTo(NOW);
        assertThatThrownBy(fine::requirePayableByCard).hasMessage("fine was cancelled");
        assertThatThrownBy(fine::markPaid).hasMessage("fine was cancelled");
    }

    @Test
    @DisplayName("A paid fine stays paid under review, and accepting its contest refunds it")
    void testAcceptPaid() {
        fine.markPaid();
        fine.contest("wrong", NOW, WINDOW);
        assertThat(fine.getStatus()).isEqualTo(FineStatus.PAID);

        fine.acceptContest("you are right", "m-1", NOW);

        assertThat(fine.getStatus()).isEqualTo(FineStatus.REFUNDED);
        assertThat(fine.wasTaken()).isTrue();
    }

    @ParameterizedTest(name = "paid before: {0} -> {1}")
    @DisplayName("Rejecting the contest leaves the fine as it was: owed if it was unpaid, paid if it was paid")
    @CsvSource({"false, UNPAID", "true, PAID"})
    void testReject(boolean paid, FineStatus after) {
        if (paid) {
            fine.markPaid();
        }
        fine.contest("wrong", NOW, WINDOW);

        fine.rejectContest("the bike was late", "m-1", NOW);

        assertThat(fine.getStatus()).isEqualTo(after);
        assertThat(fine.getContest().getStatus()).isEqualTo(ContestStatus.REJECTED);
        assertThat(fine.isContestable(NOW, WINDOW)).isFalse();
        assertThatThrownBy(() -> fine.acceptContest("changed my mind", "m-1", NOW))
            .hasMessage("fine has no contest to decide");
    }

    @Test
    @DisplayName("A late return taken from the deposit while under review is refunded when the contest is accepted")
    void testTakenFromTheDepositUnderReview() {
        Fine late = Fine.lateReturn("f-2", "u-1", "p-1", 3, new BigDecimal("6.00"), GIVEN);
        late.contest("I was in hospital", NOW, WINDOW);

        late.markPaid();
        late.acceptContest("sorry to hear it", "m-1", NOW);

        assertThat(late.getStatus()).isEqualTo(FineStatus.REFUNDED);
    }
}
