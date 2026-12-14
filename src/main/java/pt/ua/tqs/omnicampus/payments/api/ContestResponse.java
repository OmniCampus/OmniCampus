package pt.ua.tqs.omnicampus.payments.api;

import java.time.Instant;

import pt.ua.tqs.omnicampus.payments.domain.ContestStatus;
import pt.ua.tqs.omnicampus.payments.domain.FineContest;

/** The contest of a fine as its user sees it: their reason, and the reply once it is decided (SCRUM-63). */
public record ContestResponse(ContestStatus status, String reason, Instant contestedAt, String reply,
                              Instant decidedAt) {

    /** Null when the fine was never contested. */
    public static ContestResponse of(FineContest contest) {
        return contest == null ? null : new ContestResponse(contest.getStatus(), contest.getReason(),
            contest.getContestedAt(), contest.getReply(), contest.getDecidedAt());
    }
}
