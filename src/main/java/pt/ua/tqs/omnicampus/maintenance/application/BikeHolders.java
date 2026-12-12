package pt.ua.tqs.omnicampus.maintenance.application;

import org.springframework.stereotype.Component;

import pt.ua.tqs.omnicampus.domain.ReservationStatus;
import pt.ua.tqs.omnicampus.domain.RideStatus;
import pt.ua.tqs.omnicampus.plans.application.PlanService;
import pt.ua.tqs.omnicampus.repository.ReservationRepository;
import pt.ua.tqs.omnicampus.repository.RideRepository;

/** Who a bike in use or reserved is held for, so only they report a problem with it (SCRUM-75). */
@Component
public class BikeHolders {

    private final RideRepository rides;
    private final ReservationRepository reservations;
    private final PlanService plans;

    public BikeHolders(RideRepository rides, ReservationRepository reservations, PlanService plans) {
        this.rides = rides;
        this.reservations = reservations;
        this.plans = plans;
    }

    /** Whether the user rides the bike, reserved it, or has it for their plan. */
    public boolean isHeldBy(String bikeId, String userId) {
        return rides.existsByUserIdAndBikeIdAndStatus(userId, bikeId, RideStatus.IN_PROGRESS)
            || reservations.existsByUserIdAndBikeIdAndStatus(userId, bikeId, ReservationStatus.CONFIRMED)
            || plans.holdsBike(userId, bikeId);
    }
}
