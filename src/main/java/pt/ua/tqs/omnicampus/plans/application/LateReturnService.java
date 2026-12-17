package pt.ua.tqs.omnicampus.plans.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.payments.application.FineRules;
import pt.ua.tqs.omnicampus.payments.application.FineService;
import pt.ua.tqs.omnicampus.payments.domain.LateReturnFine;
import pt.ua.tqs.omnicampus.plans.api.LateReturnResponse;
import pt.ua.tqs.omnicampus.plans.domain.DepositStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;
import pt.ua.tqs.omnicampus.plans.infrastructure.RentalPlanRepository;
import pt.ua.tqs.omnicampus.service.BikeService;

/**
 * The late return of a plan bike (plans module, BR-20): the fine per day taken from the deposit, the forfeit after 30
 * days, and the plans the operator sees still out.
 */
@Service
public class LateReturnService {

    /** A plan whose last day has passed and its bike is not back yet. */
    private static final List<PlanStatus> OUT = List.of(PlanStatus.ACTIVE, PlanStatus.NOT_RETURNED);

    private final RentalPlanRepository planRepository;
    private final FineService fines;
    private final PlanRules planRules;
    private final FineRules fineRules;
    private final BikeService bikes;
    private final Clock clock;

    public LateReturnService(RentalPlanRepository planRepository, FineService fines, PlanRules planRules,
                             FineRules fineRules, BikeService bikes, Clock clock) {
        this.planRepository = planRepository;
        this.fines = fines;
        this.planRules = planRules;
        this.fineRules = fineRules;
        this.bikes = bikes;
        this.clock = clock;
    }

    /** The plan bikes still out after their last day, which the daily job fines one by one. */
    @Transactional(readOnly = true)
    public List<String> dueForReturn() {
        return planRepository.findDueForReturn(OUT, today()).stream().map(RentalPlan::getId).toList();
    }

    /**
     * The daily run of BR-20 for one plan, in its own transaction: fines the plan bike still out after its last day,
     * keeps the amount of an earlier run up to date instead of fining twice, and forfeits the deposit and flags the
     * plan NOT_RETURNED after 30 days. Returns whether the plan was still out.
     */
    @Transactional
    public boolean fineLateReturn(String planId) {
        Instant now = clock.instant();
        Optional<RentalPlan> found = planRepository.lockById(planId);
        if (found.isEmpty() || !OUT.contains(found.get().getStatus())
            || !found.get().getEndDate().isBefore(LocalDate.ofInstant(now, planRules.timeZone()))) {
            return false;
        }
        RentalPlan plan = found.get();
        LateReturnFine charge = chargeOf(plan, now);
        boolean forfeited = charge.days() >= fineRules.lateReturnForfeitDays();
        if (forfeited) {
            plan.flagNotReturned();
            if (plan.getDepositStatus() == DepositStatus.HELD) {
                plan.forfeitDeposit();
            }
        }
        if (charge.fine().signum() > 0) {
            fines.recordLateReturn(plan.getId(), plan.getUserId(), charge.days(), charge.fine());
            if (forfeited) {
                fines.settleLateReturnFromDeposit(plan.getId());
            }
        }
        return true;
    }

    /** The plans still out, with what their return would cost now, for the operator. */
    @Transactional(readOnly = true)
    public List<LateReturnResponse> listLateReturns() {
        Instant now = clock.instant();
        List<RentalPlan> late = planRepository.findDueForReturn(OUT, today());
        Map<String, String> frames = bikes.frameNumbers(late.stream().map(RentalPlan::getBikeId).distinct().toList());
        return late.stream()
            .map(plan -> LateReturnResponse.of(plan, frames.get(plan.getBikeId()), chargeOf(plan, now)))
            .toList();
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), planRules.timeZone());
    }

    private LateReturnFine chargeOf(RentalPlan plan, Instant at) {
        // BR-33: rule changes apply only to new plans, so the cap is the deposit this plan paid, not today's rule.
        return LateReturnFine.of(plan.dueAt(planRules.timeZone()), at, fineRules.lateReturnPerDay(),
            plan.getDepositAmount());
    }
}
