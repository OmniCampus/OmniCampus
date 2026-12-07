package pt.ua.tqs.omnicampus.dto;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import pt.ua.tqs.omnicampus.payments.api.FineResponse;
import pt.ua.tqs.omnicampus.plans.api.PlanResponse;
import pt.ua.tqs.omnicampus.plans.api.WaitingRequestResponse;

/**
 * The end user's dashboard (SCRUM-68): what they are using now, their plan or waiting request, their past rides and
 * the money they owe or paid. Payments and refunds join {@code money} with SCRUM-52 and SCRUM-61.
 */
public record ActivityResponse(CurrentUse current, PlanResponse plan, WaitingRequestResponse waitingRequest,
                               List<PastRide> pastRides, List<MoneyMovement> money) {

    public enum CurrentKind {
        RESERVATION,
        RIDE
    }

    public enum MoneyKind {
        FINE
    }

    /**
     * The active reservation or ride, with its bike and period; a ride also has the whole minutes left before its
     * overtime starts (BR-19), never fewer than zero.
     */
    public record CurrentUse(CurrentKind kind, String id, String bikeId, Instant start, Instant end, Long minutesLeft) {

        public static CurrentUse ride(RideResponse ride, Instant now) {
            long left = Math.max(0, Duration.between(now, ride.dueAt()).toMinutes());
            return new CurrentUse(CurrentKind.RIDE, ride.id(), ride.bikeId(), ride.startedAt(), ride.dueAt(), left);
        }

        public static CurrentUse reservation(ReservationResponse reservation) {
            return new CurrentUse(CurrentKind.RESERVATION, reservation.id(), reservation.bikeId(), reservation.start(),
                reservation.end(), null);
        }
    }

    /** A ride that ended, with its terminals by name and the fines given for it, if any. */
    public record PastRide(String id, Instant startedAt, Instant endedAt, String fromTerminal, String toTerminal,
                           Long durationMinutes, Integer overtimeMinutes, BigDecimal fine) {
    }

    /** An amount owed or paid, with its reason and status. */
    public record MoneyMovement(MoneyKind kind, String id, BigDecimal amount, String reason, String status,
                                Instant at) {

        public static MoneyMovement fine(FineResponse fine) {
            return new MoneyMovement(MoneyKind.FINE, fine.id(), fine.amount(), fine.reason(), fine.status().name(),
                fine.createdAt());
        }
    }
}
