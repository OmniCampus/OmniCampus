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
import pt.ua.tqs.omnicampus.payments.api.PaymentResponse;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.payments.domain.FineAccessDeniedException;
import pt.ua.tqs.omnicampus.payments.domain.FineStatus;
import pt.ua.tqs.omnicampus.payments.domain.FineType;
import pt.ua.tqs.omnicampus.payments.domain.Payment;
import pt.ua.tqs.omnicampus.payments.domain.PaymentCard;
import pt.ua.tqs.omnicampus.payments.domain.PaymentKind;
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

    /** What the caller has to send to the gateway: a new charge/refund, or the status of the attempt already sent. */
    public record ChargeStep(String paymentId, String customerId, String cardToken, String chargeReference,
                             String gatewayReference, BigDecimal amount, String idempotencyKey, PaymentKind kind,
                             boolean send) {

        /** Convenience constructor for a plain charge/renewal step in tests. */
        public ChargeStep(String paymentId, String cardToken, BigDecimal amount, String idempotencyKey, boolean send) {
            this(paymentId, null, cardToken, null, null, amount, idempotencyKey, PaymentKind.CHARGE, send);
        }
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

    /** The idempotency key of the {@code attempt}-th refund of a fine, counting from 0 (SCRUM-63, BR-25). */
    public static String fineRefundKey(String fineId, long attempt) {
        return "refund-fine-%s-%d".formatted(fineId, attempt);
    }

    /** The caller's next step for one of their fines; throws when they may not pay it. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ChargeStep begin(String fineId, String email) {
        Fine fine = fines.findByIdForUpdate(fineId).orElseThrow(() -> new ResourceNotFoundException("fine not found"));
        if (!fine.getUserId().equals(users.idOf(email))) {
            throw new FineAccessDeniedException();
        }
        fine.requirePayableByCard();
        PaymentCard card = cards.findById(fine.getUserId())
            .orElseThrow(() -> new BusinessRuleViolationException(NO_CARD));
        return next(fine, card);
    }

    /** The next step for a fine that became due, or empty when it needs no charge (not unpaid, or no card). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<ChargeStep> beginQuietly(String fineId) {
        Optional<Fine> fine = fines.findByIdForUpdate(fineId);
        if (fine.isEmpty() || fine.get().getStatus() != FineStatus.UNPAID) {
            return Optional.empty();
        }
        return cards.findById(fine.get().getUserId()).map(card -> next(fine.get(), card));
    }

    /** Reconciles the attempt that got no answer, or stores a new one with a new key after a decline or a failure. */
    private ChargeStep next(Fine fine, PaymentCard card) {
        Optional<Payment> last = payments.findFirstByFineIdOrderByCreatedAtDesc(fine.getId());
        if (last.isPresent() && last.get().isOpen()) {
            Payment open = last.get();
            return new ChargeStep(open.getId(), card.getCustomerId(), paymentMethodOf(open, card), null,
                open.getGatewayReference(), fine.getAmount(), open.getIdempotencyKey(), open.getKind(), false);
        }
        String key = fineKey(fine.getId(), payments.countByFineId(fine.getId()));
        Payment payment = payments.save(new Payment(UUID.randomUUID().toString(), fine, card.getCardToken(), key,
            clock.instant()));
        return new ChargeStep(payment.getId(), card.getCustomerId(), card.getCardToken(), null, null, fine.getAmount(),
            key, PaymentKind.CHARGE, true);
    }

    /** Records the answer of the gateway and pays the fine when it was authorised; returns the fine. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Fine settle(String paymentId, ChargeOutcome outcome) {
        Payment payment = payments.findById(paymentId)
            .orElseThrow(() -> new ResourceNotFoundException("payment not found"));
        payment.settle(statusOf(outcome));
        payments.save(payment);
        Fine fine = fines.findByIdForUpdate(payment.getFineId())
            .orElseThrow(() -> new ResourceNotFoundException("fine not found"));
        if (outcome == ChargeOutcome.AUTHORISED && fine.getStatus() == FineStatus.UNPAID) {
            fine.markPaid();
            fines.save(fine);
        }
        return fine;
    }

    /** Keeps the gateway reference of an attempt that reached the gateway (a Stripe PaymentIntent/Refund id). */
    @Transactional
    public void recordReference(String paymentId, String reference) {
        if (reference == null) {
            return;
        }
        payments.findById(paymentId).ifPresent(payment -> {
            payment.recordReference(reference);
            payments.save(payment);
        });
    }

    /** Whether a charge of the fine was sent and not answered yet, so the money may have been taken (BR-25). */
    @Transactional(readOnly = true)
    public boolean hasOpenCharge(String fineId) {
        return payments.findFirstByFineIdAndKindOrderByCreatedAtDesc(fineId, PaymentKind.CHARGE)
            .filter(Payment::isOpen).isPresent();
    }

    /** Whether a refund of the fine was sent and not answered yet, so it may have been made (BR-25). */
    @Transactional(readOnly = true)
    public boolean hasOpenRefund(String fineId) {
        return payments.findFirstByFineIdAndKindOrderByCreatedAtDesc(fineId, PaymentKind.REFUND)
            .filter(Payment::isOpen).isPresent();
    }

    /** The next step to give a paid fine back to its user's card (SCRUM-63, BR-24), under a key of its own (BR-25). */
    @Transactional
    public ChargeStep beginFineRefund(Fine fine) {
        PaymentCard card = cards.findById(fine.getUserId())
            .orElseThrow(() -> new BusinessRuleViolationException(NO_CARD));
        String chargeReference = chargeReferenceOfFine(fine);
        Optional<Payment> last = payments.findFirstByFineIdAndKindOrderByCreatedAtDesc(fine.getId(),
            PaymentKind.REFUND);
        if (last.isPresent() && last.get().isOpen()) {
            Payment open = last.get();
            return new ChargeStep(open.getId(), card.getCustomerId(), paymentMethodOf(open, card), chargeReference,
                open.getGatewayReference(), fine.getAmount(), open.getIdempotencyKey(), PaymentKind.REFUND, false);
        }
        String key = fineRefundKey(fine.getId(), payments.countByFineIdAndKind(fine.getId(), PaymentKind.REFUND));
        Payment payment = payments.save(Payment.refundOf(UUID.randomUUID().toString(), fine, card.getCardToken(), key,
            clock.instant()));
        return new ChargeStep(payment.getId(), card.getCustomerId(), card.getCardToken(), chargeReference, null,
            fine.getAmount(), key, PaymentKind.REFUND, true);
    }

    /** Records the answer of the gateway to a fine's refund; the caller applies it to the fine. */
    @Transactional
    public void settleFineRefund(String paymentId, ChargeOutcome outcome) {
        Payment payment = payments.findById(paymentId)
            .orElseThrow(() -> new ResourceNotFoundException("payment not found"));
        payment.settle(statusOf(outcome));
        payments.save(payment);
    }

    /**
     * The unpaid fines of users with a card that the sweep sends to the gateway (SCRUM-61, SLO6): never sent, sent
     * without an answer (reconciled under the same key), or failed before the gateway took them. A declined charge is
     * left for the user, who pays it after changing their card.
     */
    @Transactional(readOnly = true)
    public List<String> outstandingFineIds() {
        return fines.findOutstanding(FineStatus.UNPAID, PaymentStatus.DECLINED, FineType.LATE_RETURN).stream()
            .map(Fine::getId).toList();
    }

    /**
     * The next step to charge a plan's price and deposit (SCRUM-52, BR-14): one key for the charge, reused while the
     * gateway has not settled it, so the total is authorised once (BR-25).
     */
    @Transactional
    public ChargeStep beginPlanCharge(String planId, String userId, BigDecimal amount) {
        return nextPlan(planId, userId, amount, PaymentKind.CHARGE);
    }

    /** The next step to return a plan's deposit (SCRUM-52, BR-14), under a key of its own (BR-25). */
    @Transactional
    public ChargeStep beginPlanRefund(String planId, String userId, BigDecimal amount) {
        return nextPlan(planId, userId, amount, PaymentKind.REFUND);
    }

    /** The next step to charge the price of a plan's next period (SCRUM-53, BR-15), under a key of its own (BR-25). */
    @Transactional
    public ChargeStep beginPlanRenewal(String planId, String userId, BigDecimal amount) {
        return nextPlan(planId, userId, amount, PaymentKind.RENEWAL);
    }

    /** Records the answer of the gateway to a plan's charge, refund or renewal; the caller applies it to the plan. */
    @Transactional
    public Payment settlePlan(String paymentId, ChargeOutcome outcome) {
        Payment payment = payments.findById(paymentId)
            .orElseThrow(() -> new ResourceNotFoundException("payment not found"));
        payment.settle(statusOf(outcome));
        return payments.save(payment);
    }

    /** The caller's charges and refunds, the latest first (SCRUM-68, BR-02). */
    @Transactional(readOnly = true)
    public List<PaymentResponse> listOwn(String email) {
        return payments.findByUserIdOrderByCreatedAtDesc(users.idOf(email)).stream().map(PaymentResponse::of).toList();
    }

    /** Whether the user registered a card, without which a plan cannot be charged (BR-14). */
    @Transactional(readOnly = true)
    public boolean hasCard(String userId) {
        return cards.existsById(userId);
    }

    private ChargeStep nextPlan(String planId, String userId, BigDecimal amount, PaymentKind kind) {
        PaymentCard card = cards.findById(userId)
            .orElseThrow(() -> new BusinessRuleViolationException(NO_CARD));
        String chargeReference = kind == PaymentKind.REFUND ? chargeReferenceOfPlan(planId) : null;
        Optional<Payment> last = payments.findFirstByPlanIdAndKindOrderByCreatedAtDesc(planId, kind);
        if (last.isPresent() && last.get().isOpen()) {
            Payment open = last.get();
            return new ChargeStep(open.getId(), card.getCustomerId(), paymentMethodOf(open, card), chargeReference,
                open.getGatewayReference(), open.getAmount(), open.getIdempotencyKey(), kind, false);
        }
        String prefix = switch (kind) {
            case CHARGE -> "plan";
            case REFUND -> "refund-plan";
            case RENEWAL -> "renewal-plan";
        };
        String key = "%s-%s-%d".formatted(prefix, planId, payments.countByPlanIdAndKind(planId, kind));
        Payment payment = payments.save(Payment.forPlan(UUID.randomUUID().toString(), userId, planId, amount, kind,
            card.getCardToken(), key, clock.instant()));
        return new ChargeStep(payment.getId(), card.getCustomerId(), card.getCardToken(), chargeReference, null,
            amount, key, kind, true);
    }

    private static String paymentMethodOf(Payment payment, PaymentCard card) {
        return payment.getPaymentMethod() == null ? card.getCardToken() : payment.getPaymentMethod();
    }

    /**
     * The charge a paid fine came from: its own card charge, or for a damage fine already taken from a plan's deposit,
     * the plan's charge (BR-22, BR-24). Without a reference the gateway cannot return the money.
     */
    private String chargeReferenceOfFine(Fine fine) {
        Optional<String> ownCharge = payments.findFirstByFineIdAndKindAndStatusOrderByCreatedAtDesc(fine.getId(),
                PaymentKind.CHARGE, PaymentStatus.AUTHORISED)
            .map(Payment::getGatewayReference);
        if (ownCharge.isPresent() || fine.getPlanId() == null) {
            return ownCharge.orElse(null);
        }
        return payments.findFirstByPlanIdAndKindAndStatusOrderByCreatedAtDesc(fine.getPlanId(), PaymentKind.CHARGE,
                PaymentStatus.AUTHORISED)
            .map(Payment::getGatewayReference)
            .orElse(null);
    }

    private String chargeReferenceOfPlan(String planId) {
        return payments.findFirstByPlanIdAndKindAndStatusOrderByCreatedAtDesc(planId, PaymentKind.CHARGE,
                PaymentStatus.AUTHORISED)
            .map(Payment::getGatewayReference).orElse(null);
    }

    private static PaymentStatus statusOf(ChargeOutcome outcome) {
        return switch (outcome) {
            case AUTHORISED -> PaymentStatus.AUTHORISED;
            case DECLINED -> PaymentStatus.DECLINED;
            case PENDING -> PaymentStatus.NO_ANSWER;
            case FAILED -> PaymentStatus.FAILED;
        };
    }

    @Transactional(readOnly = true)
    public String userIdOf(String email) {
        return users.idOf(email);
    }

    @Transactional(readOnly = true)
    public String customerIdOf(String userId) {
        return cards.findById(userId).map(PaymentCard::getCustomerId).orElse(null);
    }

    @Transactional
    public void saveCard(String userId, RegisteredCard card) {
        cards.save(new PaymentCard(userId, card.customerId(), card.paymentMethodId(), clock.instant()));
        LOG.info("payment card registered by user {}", userId);
    }
}
