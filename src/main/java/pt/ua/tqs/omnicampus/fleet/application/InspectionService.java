package pt.ua.tqs.omnicampus.fleet.application;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.stereotype.Service;

import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.Ride;
import pt.ua.tqs.omnicampus.dto.BikeResponse;
import pt.ua.tqs.omnicampus.fleet.api.InspectionRequest;
import pt.ua.tqs.omnicampus.fleet.api.InspectionResponse;
import pt.ua.tqs.omnicampus.payments.api.FineResponse;
import pt.ua.tqs.omnicampus.payments.application.DamagePriceList;
import pt.ua.tqs.omnicampus.payments.application.FineService;
import pt.ua.tqs.omnicampus.payments.domain.DamageSplit;
import pt.ua.tqs.omnicampus.payments.domain.Fine;
import pt.ua.tqs.omnicampus.plans.application.PlanCheckout;
import pt.ua.tqs.omnicampus.plans.application.PlanService;
import pt.ua.tqs.omnicampus.repository.RideRepository;
import pt.ua.tqs.omnicampus.service.BikeService;

/**
 * The operator inspects a returned bike and records the damage found (SCRUM-60, BR-22). A plan bike's damage is fined
 * to the holder of its latest closed plan, from the deposit first; a short-use bike's to the rider of its last ride.
 */
@Service
public class InspectionService {

    public static final String NOTHING_TO_INSPECT = "the bike has no return to inspect";

    private final BikeService bikes;
    private final PlanService plans;
    private final FineService fines;
    private final RideRepository rides;
    private final DamagePriceList prices;

    public InspectionService(BikeService bikes, PlanService plans, FineService fines, RideRepository rides,
                             DamagePriceList prices) {
        this.bikes = bikes;
        this.plans = plans;
        this.fines = fines;
        this.rides = rides;
        this.prices = prices;
    }

    public InspectionResponse inspect(String bikeId, InspectionRequest request) {
        BikeResponse bike = bikes.get(bikeId);
        if (bike.state() == BikeState.IN_USE) {
            throw new BusinessRuleViolationException(PlanCheckout.NOT_RETURNED);
        }
        // Every item is priced before anything is recorded, so an unknown item fines nobody.
        List<PlanCheckout.Damage> damage = request.damage().stream()
            .map(item -> new PlanCheckout.Damage(item.toUpperCase(Locale.ROOT), prices.priceOf(item)))
            .toList();
        if (bike.usage() == BikeUsage.PLAN) {
            Optional<PlanCheckout.Inspection> inspected = plans.inspectReturn(bikeId, damage);
            if (inspected.isPresent()) {
                PlanCheckout.Inspection inspection = inspected.get();
                return new InspectionResponse(bikeId, inspection.plan().getUserId(), null, inspection.plan().getId(),
                    responses(inspection.fines()), inspection.plan().getDepositRefund(),
                    inspection.plan().getDepositStatus());
            }
        }
        return inspectRide(bikeId, damage);
    }

    /** The rider of the bike's last ride pays each damage in full: a ride holds no deposit. */
    private InspectionResponse inspectRide(String bikeId, List<PlanCheckout.Damage> damage) {
        Ride ride = rides.findFirstByBikeIdAndEndedAtIsNotNullOrderByEndedAtDesc(bikeId)
            .orElseThrow(() -> new BusinessRuleViolationException(NOTHING_TO_INSPECT));
        List<Fine> recorded = new ArrayList<>();
        for (PlanCheckout.Damage each : damage) {
            recorded.addAll(fines.recordDamage(ride.getUserId(), ride.getId(), null, each.item(),
                DamageSplit.of(each.price(), BigDecimal.ZERO)));
        }
        return new InspectionResponse(bikeId, ride.getUserId(), ride.getId(), null, responses(recorded), null, null);
    }

    private static List<FineResponse> responses(List<Fine> recorded) {
        return recorded.stream().map(FineResponse::of).toList();
    }
}
