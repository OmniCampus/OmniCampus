package pt.ua.tqs.omnicampus.payments.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.FineAccessDeniedException;
import pt.ua.tqs.omnicampus.payments.domain.FineStatus;
import pt.ua.tqs.omnicampus.payments.domain.Payment;
import pt.ua.tqs.omnicampus.payments.domain.PaymentCard;
import pt.ua.tqs.omnicampus.payments.domain.PaymentStatus;
import pt.ua.tqs.omnicampus.payments.infrastructure.FineRepository;
import pt.ua.tqs.omnicampus.payments.infrastructure.PaymentCardRepository;
import pt.ua.tqs.omnicampus.payments.infrastructure.PaymentRepository;
import pt.ua.tqs.omnicampus.service.UserService;

/**
 * The attempts to charge a fine, each one a short transaction (SCRUM-61, BR-25). An attempt is stored with its
 * idempotency key before the gateway is called, so the key survives a restart and a retry is never a second charge;
 * the gateway is never called while the fine is locked.
 */
@Service
public class PaymentAttempts {

    public static final String NO_CARD = "no payment card registered";

    private static final Logger LOG = LoggerFactory.getLogger(PaymentAttempts.class);

    /** What the caller has to send to the gateway: a new charge, or the status of the attempt already sent. */
    public record ChargeStep(String paymentId, String cardToken, BigDecimal amount, String idempotencyKey,
                             boolean send) {
    }

    private final FineRepository fines;
    private final PaymentRepository payments;
    private final PaymentCardRepository cards;
    private final UserService users;
    private final Clock clock;

    public PaymentAttempts(FineRepository fines, PaymentRepository payments, PaymentCardRepository cards,
                           UserService users, Clock clock) {
        this.fines = fines;
        this.payments = payments;
        this.cards = cards;
        this.users = users;
        this.clock = clock;
    }

    /**
     * The idempotency key of the {@code attempt}-th charge of a fine, counting from 0: reused for every retry of that
     * charge, and a new one only after a decline or a failure (BR-25).
     */
    public static String fineKey(String fineId, long attempt) {
        return "fine-%s-%d".formatted(fineId, attempt);
    }

    /** The caller's next step for one of their fines; throws when they may not pay it. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ChargeStep begin(String fineId, String email) {
        Fine fine = fines.findByIdForUpdate(fineId).orElseThrow(() -> new ResourceNotFoundException("fine not found"));
        if (!fine.getUserId().equals(users.idOf(email))) {
            throw new FineAccessDeniedException();
        }
        if (fine.getStatus() == FineStatus.PAID) {
            throw new BusinessRuleViolationException(Fine.ALREADY_PAID);
        }
        PaymentCard card = cards.findById(fine.getUserId())
            .orElseThrow(() -> new BusinessRuleViolationException(NO_CARD));
        return next(fine, card);
    }

    /** The next step for a fine that became due, or empty when it needs no charge (paid, or no card). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<ChargeStep> beginQuietly(String fineId) {
        Optional<Fine> fine = fines.findByIdForUpdate(fineId);
        if (fine.isEmpty() || fine.get().getStatus() == FineStatus.PAID) {
            return Optional.empty();
        }
        return cards.findById(fine.get().getUserId()).map(card -> next(fine.get(), card));
    }

    /** Reconciles the attempt that got no answer, or stores a new one with a new key after a decline or a failure. */
    private ChargeStep next(Fine fine, PaymentCard card) {
        Optional<Payment> last = payments.findFirstByFineIdOrderByCreatedAtDesc(fine.getId());
        if (last.isPresent() && last.get().isOpen()) {
            return new ChargeStep(last.get().getId(), card.getCardToken(), fine.getAmount(),
                last.get().getIdempotencyKey(), false);
        }
        String key = fineKey(fine.getId(), payments.countByFineId(fine.getId()));
        Payment payment = payments.save(new Payment(UUID.randomUUID().toString(), fine, key, clock.instant()));
        return new ChargeStep(payment.getId(), card.getCardToken(), fine.getAmount(), key, true);
    }

    /** Records the answer of the gateway and pays the fine when it was authorised; returns the fine. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Fine settle(String paymentId, ChargeOutcome outcome) {
        Payment payment = payments.findById(paymentId)
            .orElseThrow(() -> new ResourceNotFoundException("payment not found"));
        payment.settle(switch (outcome) {
            case AUTHORISED -> PaymentStatus.AUTHORISED;
            case DECLINED -> PaymentStatus.DECLINED;
            case PENDING -> PaymentStatus.NO_ANSWER;
            case FAILED -> PaymentStatus.FAILED;
        });
        payments.save(payment);
        Fine fine = fines.findByIdForUpdate(payment.getFineId())
            .orElseThrow(() -> new ResourceNotFoundException("fine not found"));
        if (outcome == ChargeOutcome.AUTHORISED && fine.getStatus() != FineStatus.PAID) {
            fine.markPaid();
            fines.save(fine);
        }
        return fine;
    }

    /**
     * The unpaid fines of users with a card that the sweep sends to the gateway (SCRUM-61, SLO6): never sent, sent
     * without an answer (reconciled under the same key), or failed before the gateway took them. A declined charge is
     * left for the user, who pays it after changing their card.
     */
    @Transactional(readOnly = true)
    public List<String> outstandingFineIds() {
        return fines.findOutstanding(FineStatus.UNPAID, PaymentStatus.DECLINED).stream().map(Fine::getId).toList();
    }

    @Transactional
    public void registerCard(String email, String cardToken) {
        String userId = users.idOf(email);
        cards.save(new PaymentCard(userId, cardToken, clock.instant()));
        LOG.info("payment card registered by user {}", userId);
    }
}
