package pt.ua.tqs.omnicampus.plans.api;

import java.math.BigDecimal;
import java.time.LocalDate;

import pt.ua.tqs.omnicampus.payments.domain.LateReturnFine;
import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;

/** A plan bike still out after its last day: what its return costs now and what is left of its deposit (BR-20). */
public record LateReturnResponse(String planId, String userId, String bikeId, String frameNumber, LocalDate endDate,
                                 long daysLate, BigDecimal fine, BigDecimal refund, PlanStatus status) {

    public static LateReturnResponse of(RentalPlan plan, String frameNumber, LateReturnFine charge) {
        return new LateReturnResponse(plan.getId(), plan.getUserId(), plan.getBikeId(), frameNumber,
            plan.getEndDate(), charge.days(), charge.fine(), charge.refund(), plan.getStatus());
    }
}
