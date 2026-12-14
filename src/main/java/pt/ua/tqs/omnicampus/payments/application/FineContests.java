package pt.ua.tqs.omnicampus.payments.application;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts.ChargeStep;
import pt.ua.tqs.omnicampus.payments.domain.ContestStatus;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.FineAccessDeniedException;
import pt.ua.tqs.omnicampus.payments.domain.FineStatus;
import pt.ua.tqs.omnicampus.payments.infrastructure.FineRepository;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;
import pt.ua.tqs.omnicampus.service.UserService;

/**
 * The contests of fines (SCRUM-63, BR-24), each step a short transaction that locks the fine, so a contest, a payment
 * and a decision never cross. {@link ContestReview} calls the gateway between the steps, with nothing locked.
 */
@Service
public class FineContests {

    public static final String PAYMENT_IN_PROGRESS = "a payment of this fine is in progress, try again later";
    public static final String REFUND_IN_PROGRESS = "a refund of this fine is in progress, accept the contest again";

    private static final String FINE_NOT_FOUND = "fine not found";
    private static final Logger LOG = LoggerFactory.getLogger(FineContests.class);

    private final FineRepository fines;
    private final PaymentAttempts attempts;
    private final PolicyService policy;
    private final UserService users;
    private final Clock clock;

    public FineContests(FineRepository fines, PaymentAttempts attempts, PolicyService policy, UserService users,
                        Clock clock) {
        this.fines = fines;
        this.attempts = attempts;
        this.policy = policy;
        this.users = users;
        this.clock = clock;
    }

    /**
     * The caller contests one of their fines, within the window of BR-24 and once. A charge still without an answer may
     * have paid the fine, so the contest waits until it is known whether there is something to refund.
     */
    @Transactional
    public Fine contest(String email, String fineId, String reason) {
        Fine fine = lock(fineId);
        if (!fine.getUserId().equals(users.idOf(email))) {
            throw new FineAccessDeniedException();
        }
        if (fine.getStatus() == FineStatus.UNPAID && attempts.hasOpenCharge(fineId)) {
            throw new BusinessRuleViolationException(PAYMENT_IN_PROGRESS);
        }
        fine.contest(reason.trim(), clock.instant(), policy.contestWindow());
        LOG.info("fine {} contested by user {}", fine.getId(), fine.getUserId());
        return fine;
    }

    /** The fines whose contest waits for a decision, the oldest contest first. */
    @Transactional(readOnly = true)
    public List<Fine> pending() {
        return fines.findByContestStatusOrderByContestContestedAtAsc(ContestStatus.PENDING);
    }

    /**
     * Accepts the contest of a fine that was not paid, which is cancelled, or returns the refund to send first when it
     * was: the contest stays pending until the money is back, so a failed refund can be tried again.
     */
    @Transactional
    public Optional<ChargeStep> beginAcceptance(String managerEmail, String fineId, String reply) {
        Fine fine = lock(fineId);
        fine.requirePendingContest();
        if (fine.getStatus() == FineStatus.PAID) {
            return Optional.of(attempts.beginFineRefund(fine));
        }
        accept(fine, managerEmail, reply);
        return Optional.empty();
    }

    /** Records the answer to the refund and, when it was made, accepts the contest; a repeated answer changes nothing. */
    @Transactional
    public void settleAcceptance(String managerEmail, String fineId, String reply, String paymentId,
                                 ChargeOutcome outcome) {
        Fine fine = lock(fineId);
        attempts.settleFineRefund(paymentId, outcome);
        if (outcome == ChargeOutcome.AUTHORISED && fine.hasPendingContest()) {
            accept(fine, managerEmail, reply);
        }
    }

    /** Rejects the contest: an unpaid fine is owed again. Refused while a refund may already have been made (BR-25). */
    @Transactional
    public void reject(String managerEmail, String fineId, String reply) {
        Fine fine = lock(fineId);
        fine.requirePendingContest();
        if (attempts.hasOpenRefund(fineId)) {
            throw new BusinessRuleViolationException(REFUND_IN_PROGRESS);
        }
        String managerId = users.idOf(managerEmail);
        fine.rejectContest(reply.trim(), managerId, clock.instant());
        LOG.info("contest of fine {} rejected by manager {}", fine.getId(), managerId);
    }

    @Transactional(readOnly = true)
    public Fine get(String fineId) {
        return fines.findById(fineId).orElseThrow(() -> new ResourceNotFoundException(FINE_NOT_FOUND));
    }

    private void accept(Fine fine, String managerEmail, String reply) {
        String managerId = users.idOf(managerEmail);
        fine.acceptContest(reply.trim(), managerId, clock.instant());
        LOG.info("contest of fine {} accepted by manager {}: {}", fine.getId(), managerId, fine.getStatus());
    }

    private Fine lock(String fineId) {
        return fines.findByIdForUpdate(fineId).orElseThrow(() -> new ResourceNotFoundException(FINE_NOT_FOUND));
    }
}
