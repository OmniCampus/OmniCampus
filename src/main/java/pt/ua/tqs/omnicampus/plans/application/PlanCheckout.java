package pt.ua.tqs.omnicampus.plans.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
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
import pt.ua.tqs.omnicampus.payments.domain.Fine;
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

    public static final String NOT_RETURNED = "bike was not returned";
    private static final String PLAN_NOT_FOUND = "plan not found";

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

    /**
     * Locks the caller's plan whose bike was returned, at its end or early (SCRUM-53, BR-15), settles its late-return
     * fines from the deposit (BR-20) and prepares the refund of what is left (BR-14); the price is never refunded. A
     * deposit fully taken by fines is forfeited, with no gateway call.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Closing beginRefund(String email, String planId) {
        RentalPlan plan = lock(email, planId);
        requireClosable(plan);
        BigDecimal refundable = refundableDepositOf(plan);
        if (refundable.signum() == 0) {
            settleFinesFromDeposit(plan);
            closeWithBikeReturned(plan);
            return new Closing(plan, Optional.empty());
        }
        return new Closing(plan, Optional.of(attempts.beginPlanRefund(plan.getId(), plan.getUserId(), refundable)));
    }

    /** Records the refund's answer and closes the plan when the deposit went back; otherwise the plan stays ACTIVE. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public RentalPlan settleRefund(String paymentId, ChargeOutcome outcome) {
        Payment payment = attempts.settlePlan(paymentId, outcome);
        RentalPlan plan = lockById(payment.getPlanId());
        if (outcome == ChargeOutcome.AUTHORISED && plan.getStatus() == PlanStatus.ACTIVE) {
            settleFinesFromDeposit(plan);
            plan.refundDeposit();
            closeWithBikeReturned(plan);
        }
        return plan;
    }

    /** The plan is closed and its bike waits for the operator's inspection before it is offered again (SCRUM-53). */
    private void closeWithBikeReturned(RentalPlan plan) {
        plan.close();
        plans.save(plan);
        bikes.returnFromPlan(plan.getBikeId());
    }

    /**
     * The caller's plan, if it can be renewed now (SCRUM-53, BR-15): active, in its last {@code windowDays} days, and
     * with no unpaid fine (BR-23). Read before the priority of the waiting list is checked, and checked again under
     * the lock.
     */
    @Transactional(readOnly = true)
    public RentalPlan renewable(String email, String planId, int windowDays) {
        RentalPlan plan = plans.findById(planId).orElseThrow(() -> new ResourceNotFoundException(PLAN_NOT_FOUND));
        requireOwner(plan, email);
        requireRenewable(plan, windowDays);
        return plan;
    }

    /** Locks the caller's renewable plan and returns the attempt that charges the price of the next period (BR-15). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ChargeStep beginRenewal(String email, String planId, BigDecimal price, int windowDays) {
        RentalPlan plan = lock(email, planId);
        requireRenewable(plan, windowDays);
        return attempts.beginPlanRenewal(plan.getId(), plan.getUserId(), price);
    }

    /**
     * Records the gateway's answer to a renewal and, when it authorised, moves the end of the plan to {@code newEnd}
     * at the price charged (BR-15). An answer settled twice moves it once.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public RentalPlan settleRenewal(String paymentId, ChargeOutcome outcome, LocalDate newEnd) {
        Payment payment = attempts.settlePlan(paymentId, outcome);
        RentalPlan plan = lockById(payment.getPlanId());
        if (outcome == ChargeOutcome.AUTHORISED && plan.getStatus() == PlanStatus.ACTIVE
            && plan.getEndDate().isBefore(newEnd)) {
            plan.renew(newEnd, payment.getAmount());
            plans.save(plan);
        }
        return plan;
    }

    private void requireRenewable(RentalPlan plan, int windowDays) {
        plan.requireRenewable(LocalDate.ofInstant(clock.instant(), rules.timeZone()), windowDays);
        fines.requireNoUnpaidFines(plan.getUserId());
    }

    /**
     * BR-14: the payment deadline of an unpaid plan passed, so it expires and its bike is free again. Runs in its own
     * transaction, so one plan that fails never stops the others.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean expireUnpaid(String planId) {
        Optional<RentalPlan> found = plans.findByIdForUpdate(planId);
        if (found.isEmpty() || !found.get().paymentOverdue(clock.instant())) {
            return false;
        }
        RentalPlan plan = found.get();
        plan.expire();
        plans.save(plan);
        bikes.releaseFromPlan(plan.getBikeId());
        return true;
    }

    /** What is left of the deposit once the late-return fines are taken from it (BR-20), never below zero. */
    private BigDecimal refundableDepositOf(RentalPlan plan) {
        BigDecimal owed = fines.unpaidLateReturns(plan.getUserId()).stream().map(Fine::getAmount)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        return plan.getDepositAmount().subtract(owed).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    /** The plan bikes whose payment deadline passed, which the sweep expires. */
    @Transactional(readOnly = true)
    public List<String> overdueUnpaid() {
        return plans.findByStatusAndPaymentExpiresAtBefore(PlanStatus.PENDING_PAYMENT, clock.instant()).stream()
            .map(RentalPlan::getId).toList();
    }

    /** BR-20: the late-return fines are paid out of the deposit, so nothing is charged to the card for them. */
    private void settleFinesFromDeposit(RentalPlan plan) {
        List<Fine> lateReturns = fines.unpaidLateReturns(plan.getUserId());
        BigDecimal owed = lateReturns.stream().map(Fine::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        lateReturns.forEach(Fine::markPaid);
        if (plan.getDepositAmount().signum() > 0 && owed.compareTo(plan.getDepositAmount()) >= 0) {
            plan.forfeitDeposit();
        }
    }

    private void requireClosable(RentalPlan plan) {
        if (plan.getStatus() != PlanStatus.ACTIVE) {
            throw new BusinessRuleViolationException(RentalPlan.NOT_ACTIVE);
        }
        // Ended early too (BR-15): only the bike must be back, docked at a terminal.
        if (bikes.get(plan.getBikeId()).state() == BikeState.IN_USE) {
            throw new BusinessRuleViolationException(NOT_RETURNED);
        }
        // BR-20 takes the late-return fines from the deposit; any other unpaid fine is charged, not deducted, so it
        // still blocks the close (BR-23).
        if (fines.hasOtherUnpaidFines(plan.getUserId())) {
            throw new BusinessRuleViolationException(FineService.UNPAID_FINES);
        }
    }

    private RentalPlan lock(String email, String planId) {
        RentalPlan plan = lockById(planId);
        requireOwner(plan, email);
        return plan;
    }

    private void requireOwner(RentalPlan plan, String email) {
        if (!plan.getUserId().equals(users.idOf(email))) {
            throw new PlanAccessDeniedException();
        }
    }

    private RentalPlan lockById(String planId) {
        return plans.findByIdForUpdate(planId)
            .orElseThrow(() -> new ResourceNotFoundException(PLAN_NOT_FOUND));
    }
}
