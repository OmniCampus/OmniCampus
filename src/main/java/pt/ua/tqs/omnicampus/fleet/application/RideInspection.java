package pt.ua.tqs.omnicampus.fleet.application;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.Ride;
import pt.ua.tqs.omnicampus.payments.application.FineService;
import pt.ua.tqs.omnicampus.payments.domain.DamageSplit;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.plans.application.PlanCheckout;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;
import pt.ua.tqs.omnicampus.repository.RideRepository;

/** The damage of a short-use bike, fined once to the rider of its last ride (SCRUM-60, BR-22). */
@Service
public class RideInspection {

    /** The inspected ride and its damage fines. */
    public record Result(Ride ride, List<Fine> fines) {
    }

    private final RideRepository rides;
    private final FineService fines;

    public RideInspection(RideRepository rides, FineService fines) {
        this.rides = rides;
        this.fines = fines;
    }

    /**
     * Each damage is charged in full, as a ride holds no deposit. The items are recorded together or not at all, and
     * the ride stays locked until then: a repeated or concurrent inspection finds its fines and is refused.
     */
    @Transactional
    public Result inspect(String bikeId, List<PlanCheckout.Damage> damage) {
        Ride ride = rides.findFirstByBikeIdAndEndedAtIsNotNullOrderByEndedAtDesc(bikeId)
            .flatMap(last -> rides.findByIdForUpdate(last.getId()))
            .orElseThrow(() -> new BusinessRuleViolationException(InspectionService.NOTHING_TO_INSPECT));
        if (fines.hasDamageOfRide(ride.getId())) {
            throw new BusinessRuleViolationException(RentalPlan.ALREADY_INSPECTED);
        }
        List<Fine> recorded = new ArrayList<>();
        for (PlanCheckout.Damage each : damage) {
            recorded.addAll(fines.recordDamage(ride.getUserId(), ride.getId(), null, each.item(),
                DamageSplit.of(each.price(), BigDecimal.ZERO)));
        }
        return new Result(ride, recorded);
    }
}
