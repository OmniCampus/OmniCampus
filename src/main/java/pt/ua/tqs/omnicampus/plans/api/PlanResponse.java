package pt.ua.tqs.omnicampus.plans.api;

import java.math.BigDecimal;
import java.time.LocalDate;

import pt.ua.tqs.omnicampus.plans.domain.DepositStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;

/**
 * A rental plan with its bike; it is active until the end of {@code endDate}, and holds the refundable deposit
 * {@code depositAmount} from its payment until it is closed (BR-14).
 */
public record PlanResponse(String id, PlanType planType, String bikeId, String frameNumber, LocalDate startDate,
                           LocalDate endDate, BigDecimal price, BigDecimal depositAmount, DepositStatus depositStatus,
                           PlanStatus status, boolean canRenew) {

    public static PlanResponse of(RentalPlan plan, String frameNumber, boolean canRenew) {
        return new PlanResponse(plan.getId(), plan.getPlanType(), plan.getBikeId(), frameNumber, plan.getStartDate(),
            plan.getEndDate(), plan.getPrice(), plan.getDepositAmount(), plan.getDepositStatus(), plan.getStatus(),
            canRenew);
    }

    public static PlanResponse of(RentalPlan plan, String frameNumber) {
        return of(plan, frameNumber, false);
    }
}
