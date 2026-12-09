package pt.ua.tqs.omnicampus.policy.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.policy.domain.RuleOverride;

@Repository
public interface RuleOverrideRepository extends JpaRepository<RuleOverride, String> {
}
