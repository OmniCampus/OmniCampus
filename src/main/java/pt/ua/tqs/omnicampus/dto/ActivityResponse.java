package pt.ua.tqs.omnicampus.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import pt.ua.tqs.omnicampus.payments.api.ContestResponse;
import pt.ua.tqs.omnicampus.payments.api.FineResponse;
import pt.ua.tqs.omnicampus.plans.api.PlanResponse;
import pt.ua.tqs.omnicampus.plans.api.WaitingRequestResponse;

/**
 * The end user's dashboard (SCRUM-68): what they are using now, their plan or waiting request, their past rides and
 * the money they owe. Today that money is their fines; payments (SCRUM-61) and refunds (SCRUM-52) add their kinds to
 * {@code money} when they exist.
 */
public record ActivityResponse(CurrentUse current, PlanResponse plan, WaitingRequestResponse waitingRequest,
                               List<PastRide> pastRides, List<MoneyMovement> money) {

    public enum CurrentKind {
        RESERVATION,
        RIDE
    }

    /** What a money movement is; only fines exist so far. */
    public enum MoneyKind {
        FINE
    }

    /**
     * The active reservation or ride, with its bike and period, and the whole minutes left before its overtime starts
     * (BR-19): zero at the due second and negative once overdue, so a late use never looks like one due now.
     */
    public record CurrentUse(CurrentKind kind, String id, String bikeId, String frameNumber, Instant start, Instant end,
                             long minutesLeft) {
    }

    /** A ride that ended, with its terminals by name and the fines given for it, if any. */
    public record PastRide(String id, Instant startedAt, Instant endedAt, String fromTerminal, String toTerminal,
                           Long durationMinutes, Integer overtimeMinutes, BigDecimal fine) {
    }

    /**
     * An amount owed or paid, with its reason and status. The status is the name of the movement's own status, since a
     * fine and, later, a payment or a refund each have their own lifecycle. {@code payable} is what shows the pay
     * action on the dashboard (SCRUM-61) and {@code contestable} the contest one; {@code contest} is the user's reason
     * and, once decided, the reply (SCRUM-63).
     */
    public record MoneyMovement(MoneyKind kind, String id, BigDecimal amount, String reason, String status,
                                Instant at, boolean payable, boolean contestable,
                                ContestResponse contest) {

        public static MoneyMovement fine(FineResponse fine) {
            return new MoneyMovement(MoneyKind.FINE, fine.id(), fine.amount(), fine.reason(), fine.status().name(),
                fine.createdAt(), fine.payable(), fine.contestable(), fine.contest());
        }
    }
}
