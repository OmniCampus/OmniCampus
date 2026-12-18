package pt.ua.tqs.omnicampus.payments.application;

import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.payments.api.FineResponse;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts.ChargeStep;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.FineCreated;
import pt.ua.tqs.omnicampus.payments.domain.PaymentGatewayUnavailableException;

/**
 * Paying fines through the payment gateway (SCRUM-61, BR-25): at once when the fine is created, if the user has a
 * card, and whenever the user pays an unpaid fine. The gateway is called outside the transactions of
 * {@link PaymentAttempts}, so no row stays locked during the call.
 */
@Service
public class PaymentService {

    public static final String DECLINED = "payment declined";
    public static final String NO_ANSWER = "payment gateway did not answer, try again later";
    public static final String UNAVAILABLE = "payment gateway unavailable, try again later";

    private static final Logger LOG = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentAttempts attempts;
    private final PaymentGateway gateway;

    public PaymentService(PaymentAttempts attempts, PaymentGateway gateway) {
        this.attempts = attempts;
        this.gateway = gateway;
    }

    /** The caller pays one of their unpaid fines with their card. */
    public FineResponse payFine(String email, String fineId) {
        ChargeStep step = attempts.begin(fineId, email);
        ChargeOutcome outcome = send(step);
        Fine fine = attempts.settle(step.paymentId(), outcome);
        return switch (outcome) {
            case AUTHORISED -> FineResponse.of(fine);
            case DECLINED -> throw new BusinessRuleViolationException(DECLINED);
            case PENDING -> throw new PaymentGatewayUnavailableException(NO_ANSWER);
            case FAILED -> throw new PaymentGatewayUnavailableException(UNAVAILABLE);
        };
    }

    /**
     * The caller registers the card the gateway gave them a token for, replacing any previous one. A card the gateway
     * refuses is the caller's to correct; when the gateway itself fails, they are told to try again later.
     */
    public void registerCard(String email, String cardToken) {
        String userId = attempts.userIdOf(email);
        attempts.saveCard(userId, registered(userId, cardToken));
    }

    private RegisteredCard registered(String userId, String cardToken) {
        try {
            return gateway.registerCard(userId, attempts.customerIdOf(userId), cardToken);
        } catch (PaymentCardRefusedException e) {
            throw e;
        } catch (PaymentGatewayTimeoutException e) {
            LOG.warn("the card of user {} was not registered: no answer from the gateway", userId);
            throw new PaymentGatewayUnavailableException(NO_ANSWER);
        } catch (PaymentGatewayException e) {
            LOG.warn("the card of user {} was not registered", userId, e);
            throw new PaymentGatewayUnavailableException(UNAVAILABLE);
        }
    }

    /**
     * Charges a fine that just became due (BR-19). A decline, a failure or no answer only leaves it unpaid, for the
     * user to pay or the sweep to reconcile.
     */
    public void chargeFine(String fineId) {
        attempts.beginQuietly(fineId).ifPresent(step -> attempts.settle(step.paymentId(), send(step)));
    }

    /** A fine was created: it is charged at once, after the transaction that created it committed. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onFineCreated(FineCreated event) {
        try {
            chargeFine(event.fineId());
        } catch (RuntimeException e) {
            // The sweep charges it later: a payment problem never fails the ride that created the fine.
            LOG.warn("fine {} could not be charged yet", event.fineId(), e);
        }
    }

    /** Charges the fines that were never sent to the gateway, e.g. after a crash between the fine and the charge. */
    public void chargeOutstandingFines() {
        for (String fineId : attempts.outstandingFineIds()) {
            chargeFine(fineId);
        }
    }

    /**
     * Sends an attempt to the gateway with the policy of the port (SCRUM-61, BR-25): a failure before the charge is a
     * FAILED attempt, and no answer is a PENDING one. The plan checkout reuses this path for its own charge (SCRUM-52).
     */
    public ChargeOutcome send(ChargeStep step) {
        return attempt(step,
            () -> gateway.charge(step.customerId(), step.cardToken(), step.amount(), step.idempotencyKey()),
            () -> gateway.status(step.customerId(), step.cardToken(), step.amount(), step.idempotencyKey(),
                step.gatewayReference()));
    }

    /** Sends a refund of a plan's deposit with the same policy as a charge (SCRUM-52, BR-25). */
    public ChargeOutcome refund(ChargeStep step) {
        return attempt(step,
            () -> gateway.refund(step.chargeReference(), step.cardToken(), step.amount(), step.idempotencyKey()),
            () -> gateway.statusRefund(step.chargeReference(), step.cardToken(), step.amount(),
                step.idempotencyKey(), step.gatewayReference()));
    }

    private ChargeOutcome attempt(ChargeStep step, Supplier<GatewayResult> take, Supplier<GatewayResult> status) {
        try {
            GatewayResult result = step.send() ? take.get() : reconcile(step, take, status);
            attempts.recordReference(step.paymentId(), result.reference());
            LOG.info("payment attempt {} of {} EUR: {}", step.idempotencyKey(), step.amount(), result.outcome());
            return result.outcome();
        } catch (PaymentGatewayTimeoutException e) {
            LOG.warn("payment attempt {} got no answer", step.idempotencyKey());
            return ChargeOutcome.PENDING;
        } catch (PaymentGatewayIdempotencyException e) {
            LOG.warn("payment attempt {} conflicted with an earlier request", step.idempotencyKey());
            return ChargeOutcome.PENDING;
        } catch (PaymentGatewayException e) {
            LOG.warn("payment attempt {} failed: {}", step.idempotencyKey(), e.getMessage());
            return step.send() ? ChargeOutcome.FAILED : ChargeOutcome.PENDING;
        }
    }

    /**
     * The status of an attempt already sent. A key the gateway does not know was never charged (a crash before the
     * call), so the same key is sent now; the gateway answers the first charge if it did take it, so never twice.
     */
    private GatewayResult reconcile(ChargeStep step, Supplier<GatewayResult> take, Supplier<GatewayResult> status) {
        GatewayResult answer = status.get();
        return answer.outcome() == ChargeOutcome.PENDING ? take.get() : answer;
    }
}
