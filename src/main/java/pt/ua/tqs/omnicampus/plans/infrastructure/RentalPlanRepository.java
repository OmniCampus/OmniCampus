package pt.ua.tqs.omnicampus.plans.infrastructure;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;

@Repository
public interface RentalPlanRepository extends JpaRepository<RentalPlan, String> {

    boolean existsByUserIdAndStatus(String userId, PlanStatus status);

    Optional<RentalPlan> findByUserIdAndBikeIdAndStatus(String userId, String bikeId, PlanStatus status);

    List<RentalPlan> findByUserIdOrderByCreatedAtDesc(String userId);
}
