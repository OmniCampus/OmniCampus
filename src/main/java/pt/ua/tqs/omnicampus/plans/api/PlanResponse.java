package pt.ua.tqs.omnicampus.plans.api;

import java.math.BigDecimal;
import java.time.LocalDate;

import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;

/**
 * A rental plan with its bike; it is active until the end of {@code endDate}, once its price and the refundable
 * deposit are paid (BR-14).
 */
public record PlanResponse(String id, PlanType planType, String bikeId, String frameNumber, LocalDate startDate,
                           LocalDate endDate, BigDecimal price, BigDecimal deposit, PlanStatus status) {

    public static PlanResponse of(RentalPlan plan, String frameNumber, BigDecimal deposit) {
        return new PlanResponse(plan.getId(), plan.getPlanType(), plan.getBikeId(), frameNumber, plan.getStartDate(),
            plan.getEndDate(), plan.getPrice(), deposit, plan.getStatus());
    }
}
