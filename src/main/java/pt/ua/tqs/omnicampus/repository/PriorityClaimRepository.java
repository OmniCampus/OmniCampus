package pt.ua.tqs.omnicampus.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.domain.PriorityClaim;
import pt.ua.tqs.omnicampus.domain.PriorityClaimStatus;
import pt.ua.tqs.omnicampus.domain.PriorityCriterion;

@Repository
public interface PriorityClaimRepository extends JpaRepository<PriorityClaim, String> {
    List<PriorityClaim> findByUserIdOrderByDeclaredAt(String userId);

    List<PriorityClaim> findByStatusOrderByDeclaredAt(PriorityClaimStatus status);

    Optional<PriorityClaim> findByUserIdAndCriterion(String userId, PriorityCriterion criterion);

    boolean existsByUserIdAndCriterion(String userId, PriorityCriterion criterion);
}
