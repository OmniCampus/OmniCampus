package pt.ua.tqs.omnicampus.plans.application;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.payments.application.ChargeOutcome;
import pt.ua.tqs.omnicampus.payments.application.FineService;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts.ChargeStep;
import pt.ua.tqs.omnicampus.payments.domain.Payment;
import pt.ua.tqs.omnicampus.plans.domain.PlanAccessDeniedException;
import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;
import pt.ua.tqs.omnicampus.plans.infrastructure.RentalPlanRepository;
import pt.ua.tqs.omnicampus.service.BikeService;
import pt.ua.tqs.omnicampus.service.UserService;

/**
 * The payment side of a plan (SCRUM-52): one authorisation of the price and the deposit before the plan is ACTIVE
 * (BR-14), and the refund of the deposit when the plan is closed (BR-14, BR-25). Each method is a short transaction of
 * its own, so the plan is never locked while the gateway is called.
 */
@Service
public class PlanCheckout {

    public static final String NOT_ENDED = "plan has not ended";
    public static final String NOT_RETURNED = "bike was not returned";

    /** The plan to close and, when it holds a deposit, the refund attempt to send to the gateway. */
    public record Closing(RentalPlan plan, Optional<ChargeStep> refund) {
    }

    private final RentalPlanRepository plans;
    private final PaymentAttempts attempts;
    private final BikeService bikes;
    private final FineService fines;
    private final UserService users;
    private final PlanRules rules;
    private final Clock clock;

    public PlanCheckout(RentalPlanRepository plans, PaymentAttempts attempts, BikeService bikes, FineService fines,
                        UserService users, PlanRules rules, Clock clock) {
        this.plans = plans;
        this.attempts = attempts;
        this.bikes = bikes;
        this.fines = fines;
        this.users = users;
        this.rules = rules;
        this.clock = clock;
    }

    /** A plan is charged only to a registered card, refused before a bike is held (BR-14). */
    @Transactional(readOnly = true)
    public void requireCard(String userId) {
        if (!attempts.hasCard(userId)) {
            throw new BusinessRuleViolationException(PaymentAttempts.NO_CARD);
        }
    }

    /** Locks the caller's plan awaiting payment and returns the attempt that charges its total (BR-14). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ChargeStep beginCharge(String email, String planId) {
        RentalPlan plan = lock(email, planId);
        if (plan.getStatus() != PlanStatus.PENDING_PAYMENT) {
            throw new BusinessRuleViolationException(RentalPlan.NOT_PENDING_PAYMENT);
        }
        return attempts.beginPlanCharge(plan.getId(), plan.getUserId(), plan.total());
    }

    /** Records the gateway's answer and, when it authorised, activates the plan with its deposit held (BR-14). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public RentalPlan settleCharge(String paymentId, ChargeOutcome outcome) {
        Payment payment = attempts.settlePlan(paymentId, outcome);
        RentalPlan plan = lockById(payment.getPlanId());
        // A concurrent confirmation of the same authorised charge finds the plan already active.
        if (outcome == ChargeOutcome.AUTHORISED && plan.getStatus() == PlanStatus.PENDING_PAYMENT) {
            plan.activate();
            plans.save(plan);
        }
        return plan;
    }

    /** Locks the caller's plan that ended with its bike returned, and prepares the refund of its deposit (BR-14). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Closing beginRefund(String email, String planId) {
        RentalPlan plan = lock(email, planId);
        requireClosable(plan);
        if (plan.getDepositAmount().signum() == 0) {
            plan.close();
            plans.save(plan);
            return new Closing(plan, Optional.empty());
        }
        return new Closing(plan, Optional.of(attempts.beginPlanRefund(plan.getId(), plan.getUserId(),
            plan.getDepositAmount())));
    }

    /** Records the refund's answer and closes the plan when the deposit went back; otherwise the plan stays ACTIVE. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public RentalPlan settleRefund(String paymentId, ChargeOutcome outcome) {
        Payment payment = attempts.settlePlan(paymentId, outcome);
        RentalPlan plan = lockById(payment.getPlanId());
        if (outcome == ChargeOutcome.AUTHORISED && plan.getStatus() == PlanStatus.ACTIVE) {
            plan.refundDeposit();
            plan.close();
            plans.save(plan);
        }
        return plan;
    }

    private void requireClosable(RentalPlan plan) {
        if (plan.getStatus() != PlanStatus.ACTIVE) {
            throw new BusinessRuleViolationException(RentalPlan.NOT_ACTIVE);
        }
        LocalDate today = LocalDate.ofInstant(clock.instant(), rules.timeZone());
        if (!plan.hasEnded(today)) {
            throw new BusinessRuleViolationException(NOT_ENDED);
        }
        if (bikes.get(plan.getBikeId()).state() == BikeState.IN_USE) {
            throw new BusinessRuleViolationException(NOT_RETURNED);
        }
        // A fine is taken from the deposit first (BR-20), so it is settled before the deposit goes back (BR-23).
        if (fines.hasUnpaidFines(plan.getUserId())) {
            throw new BusinessRuleViolationException(FineService.UNPAID_FINES);
        }
    }

    private RentalPlan lock(String email, String planId) {
        RentalPlan plan = lockById(planId);
        if (!plan.getUserId().equals(users.idOf(email))) {
            throw new PlanAccessDeniedException();
        }
        return plan;
    }

    private RentalPlan lockById(String planId) {
        return plans.findByIdForUpdate(planId)
            .orElseThrow(() -> new ResourceNotFoundException("plan not found"));
    }
}
