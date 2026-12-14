package pt.ua.tqs.omnicampus.payments.application;

import java.util.Optional;

import org.springframework.stereotype.Service;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts.ChargeStep;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.PaymentGatewayUnavailableException;

/**
 * The client manager's decision on a contest (SCRUM-63, BR-24). Accepting the contest of a paid fine refunds it through
 * the gateway first, outside any transaction, as {@link PaymentService} charges it.
 */
@Service
public class ContestReview {

    public static final String REFUND_DECLINED = "fine refund declined";

    private final FineContests contests;
    private final PaymentService payments;

    public ContestReview(FineContests contests, PaymentService payments) {
        this.contests = contests;
        this.payments = payments;
    }

    /** Accepts or rejects the contest with a reply to the user; returns the fine as the decision left it. */
    public Fine decide(String managerEmail, String fineId, boolean accepted, String reply) {
        if (accepted) {
            return accept(managerEmail, fineId, reply);
        }
        contests.reject(managerEmail, fineId, reply);
        return contests.get(fineId);
    }

    private Fine accept(String managerEmail, String fineId, String reply) {
        Optional<ChargeStep> refund = contests.beginAcceptance(managerEmail, fineId, reply);
        if (refund.isEmpty()) {
            return contests.get(fineId);
        }
        ChargeOutcome outcome = payments.refund(refund.get());
        contests.settleAcceptance(managerEmail, fineId, reply, refund.get().paymentId(), outcome);
        return switch (outcome) {
            case AUTHORISED -> contests.get(fineId);
            case DECLINED -> throw new BusinessRuleViolationException(REFUND_DECLINED);
            case PENDING -> throw new PaymentGatewayUnavailableException(PaymentService.NO_ANSWER);
            case FAILED -> throw new PaymentGatewayUnavailableException(PaymentService.UNAVAILABLE);
        };
    }
}
