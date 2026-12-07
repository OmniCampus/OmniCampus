package pt.ua.tqs.omnicampus.payments.application;

import java.time.Clock;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.server.ResponseStatusException;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.RideEnded;
import pt.ua.tqs.omnicampus.payments.api.FineResponse;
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
 * Paying fines through the payment gateway (SCRUM-61, BR-25): at once when a fine is created, if the user has a card,
 * and whenever the user pays an unpaid fine. Every attempt of a fine uses the same idempotency key until one is
 * declined, so a retry after no answer is never charged twice.
 */
@Service
public class PaymentService {

    public static final String DECLINED = "payment declined";
    public static final String NO_ANSWER = "payment gateway did not answer, try again later";
    public static final String NO_CARD = "no payment card registered";

    private static final Logger LOG = LoggerFactory.getLogger(PaymentService.class);

    private final FineRepository fines;
    private final PaymentRepository payments;
    private final PaymentCardRepository cards;
    private final PaymentGateway gateway;
    private final UserService users;
    private final Clock clock;

    public PaymentService(FineRepository fines, PaymentRepository payments, PaymentCardRepository cards,
                          PaymentGateway gateway, UserService users, Clock clock) {
        this.fines = fines;
        this.payments = payments;
        this.cards = cards;
        this.gateway = gateway;
        this.users = users;
        this.clock = clock;
    }

    /** The caller registers the card the gateway gave them a token for, replacing any previous one. */
    @Transactional
    public void registerCard(String email, String cardToken) {
        String userId = users.idOf(email);
        cards.save(new PaymentCard(userId, cardToken, clock.instant()));
        LOG.info("payment card registered by user {}", userId);
    }

    /**
     * The caller pays one of their unpaid fines with their card. The attempt is recorded even when it is declined or
     * not answered, so those answers do not roll the transaction back.
     */
    @Transactional(noRollbackFor = {BusinessRuleViolationException.class, ResponseStatusException.class})
    public FineResponse payFine(String email, String fineId) {
        Fine fine = fines.findByIdForUpdate(fineId).orElseThrow(() -> new ResourceNotFoundException("fine not found"));
        if (!fine.getUserId().equals(users.idOf(email))) {
            throw new FineAccessDeniedException();
        }
        if (fine.getStatus() == FineStatus.PAID) {
            throw new BusinessRuleViolationException(Fine.ALREADY_PAID);
        }
        PaymentCard card = cards.findById(fine.getUserId())
            .orElseThrow(() -> new BusinessRuleViolationException(NO_CARD));
        PaymentStatus status = attempt(fine, card);
        if (status == PaymentStatus.DECLINED) {
            throw new BusinessRuleViolationException(DECLINED);
        }
        if (status == PaymentStatus.NO_ANSWER) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, NO_ANSWER);
        }
        return FineResponse.of(fine);
    }

    /**
     * Charges the fines of a ride that just ended (BR-19) to the user's card, after the ride is saved; a decline or no
     * answer only leaves the fine unpaid, for the user to pay.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onRideEnded(RideEnded event) {
        for (Fine fine : fines.findByRideIdAndStatus(event.rideId(), FineStatus.UNPAID)) {
            cards.findById(fine.getUserId()).ifPresent(card -> attempt(fine, card));
        }
    }

    private PaymentStatus attempt(Fine fine, PaymentCard card) {
        long declined = payments.countByFineIdAndStatus(fine.getId(), PaymentStatus.DECLINED);
        String key = "fine-%s-%d".formatted(fine.getId(), declined);
        PaymentStatus status;
        try {
            ChargeOutcome outcome = gateway.charge(card.getCardToken(), fine.getAmount(), key);
            status = outcome == ChargeOutcome.AUTHORISED ? PaymentStatus.AUTHORISED : PaymentStatus.DECLINED;
        } catch (PaymentGatewayTimeoutException e) {
            status = PaymentStatus.NO_ANSWER;
        }
        payments.save(new Payment(UUID.randomUUID().toString(), fine, key, status, clock.instant()));
        if (status == PaymentStatus.AUTHORISED) {
            fine.markPaid();
            fines.save(fine);
        }
        LOG.info("payment of fine {} of user {}: {}", fine.getId(), fine.getUserId(), status);
        return status;
    }
}
